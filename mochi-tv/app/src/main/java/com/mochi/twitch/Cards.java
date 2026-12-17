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

import java.io.ByteArrayOutputStream;

/** Tarjetas de aviso con el estilo de Mochi TV, dibujadas en la tele y enviadas como foto. */
final class Cards {
    static final int W = 1200, H = 630;
    private static Typeface bold, regular;

    static void init(Context ctx) {
        try {
            bold = new Typeface.Builder(ctx.getAssets(), "nunito.ttf").setFontVariationSettings("'wght' 850").build();
            regular = new Typeface.Builder(ctx.getAssets(), "nunito.ttf").setFontVariationSettings("'wght' 600").build();
        } catch (Exception e) {
            bold = Typeface.DEFAULT_BOLD;
            regular = Typeface.DEFAULT;
        }
    }

    private static Paint text(int color, float size, boolean isBold) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setTextSize(size);
        p.setTypeface(isBold ? (bold != null ? bold : Typeface.DEFAULT_BOLD) : (regular != null ? regular : Typeface.DEFAULT));
        return p;
    }

    private static String fit(String s, Paint p, float max) {
        if (p.measureText(s) <= max) return s;
        while (s.length() > 1 && p.measureText(s + "…") > max) s = s.substring(0, s.length() - 1);
        return s + "…";
    }

    private static void brand(Canvas c, int color) {
        Paint p = text(color, 30, true);
        c.drawText("Mochi TV ✦", 48, 70, p);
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

    private static void avatar(Canvas c, Bitmap av, float cx, float cy, float r, int ring) {
        Paint ringP = new Paint(Paint.ANTI_ALIAS_FLAG);
        ringP.setColor(ring);
        c.drawCircle(cx, cy, r + 6, ringP);
        if (av == null) {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(Color.parseColor("#ff9cc2"));
            c.drawCircle(cx, cy, r, p);
            return;
        }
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

    /** Empezó un directo: miniatura del directo de fondo, avatar, nombre y EN VIVO. */
    static byte[] live(byte[] screenshotPng, byte[] avatarImg, String name, String game, int viewers) {
        Bitmap out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        c.drawColor(Color.parseColor("#1c1420"));
        Bitmap shot = decode(screenshotPng);
        if (shot != null) { drawCover(c, shot, new RectF(0, 0, W, H)); shot.recycle(); }
        Paint shade = new Paint();
        shade.setShader(new LinearGradient(0, H * 0.35f, 0, H, Color.TRANSPARENT, Color.argb(235, 20, 10, 24), Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, shade);
        Paint top = new Paint();
        top.setShader(new LinearGradient(0, 0, 0, 140, Color.argb(160, 20, 10, 24), Color.TRANSPARENT, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, 140, top);
        brand(c, Color.parseColor("#ffd0e2"));
        Bitmap av = decode(avatarImg);
        avatar(c, av, 120, H - 110, 62, Color.WHITE);
        if (av != null) av.recycle();
        Paint n = text(Color.WHITE, 64, true);
        c.drawText(fit(name, n, W - 520), 212, H - 112, n);
        Paint g = text(Color.parseColor("#f2d9e6"), 32, false);
        String sub = "empezó" + (game == null || game.isEmpty() ? "" : " · " + game) + (viewers > 0 ? " · " + viewers + " espectadores" : "");
        c.drawText(fit(sub, g, W - 260), 214, H - 62, g);
        pill(c, W - 250, H - 160, "EN VIVO", Color.parseColor("#ff4d6d"), Color.WHITE, 34);
        return toJpeg(out);
    }

    /** Reinicio: tarjeta durazno con horario y temperaturas. */
    static byte[] reboot(String cutAt, String backAt, String tempBefore, String tempNow, String reason) {
        Bitmap out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint bg = new Paint();
        bg.setShader(new LinearGradient(0, 0, W, H, Color.parseColor("#ffe0c2"), Color.parseColor("#ffc4d6"), Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, bg);
        int ink = Color.parseColor("#3a1a12");
        brand(c, Color.parseColor("#a2405c"));
        c.drawText("⚡ El Chromecast se reinició", 48, 190, text(ink, 66, true));
        c.drawText(fit("Motivo según Android: " + reason, text(ink, 30, false), W - 96), 50, 248, text(Color.parseColor("#6b3a2c"), 30, false));
        String[][] stats = {{cutAt, "se cortó"}, {backAt, "volvió"}, {tempBefore, "antes del corte"}, {tempNow, "ahora"}};
        float x = 48, w = (W - 96 - 3 * 24) / 4f;
        Paint box = new Paint(Paint.ANTI_ALIAS_FLAG);
        box.setColor(Color.argb(110, 255, 255, 255));
        for (String[] s : stats) {
            c.drawRoundRect(new RectF(x, 320, x + w, 520), 36, 36, box);
            Paint v = text(ink, 60, true);
            c.drawText(fit(s[0], v, w - 48), x + 28, 420, v);
            c.drawText(s[1], x + 30, 478, text(Color.parseColor("#6b3a2c"), 28, false));
            x += w + 24;
        }
        c.drawText("El chip se frena solo a los 88 °C", 50, 585, text(Color.parseColor("#7a4a3c"), 28, false));
        return toJpeg(out);
    }

    /** Despertador: amanecer con la hora grande. */
    static byte[] alarm(String time, String what) {
        Bitmap out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint bg = new Paint();
        bg.setShader(new LinearGradient(0, 0, W * 0.6f, H, new int[]{Color.parseColor("#ffd8a8"), Color.parseColor("#ffb4c8"), Color.parseColor("#c9b6ff")},
                null, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, bg);
        Paint sun = new Paint(Paint.ANTI_ALIAS_FLAG);
        sun.setColor(Color.argb(120, 255, 255, 255));
        c.drawCircle(W - 230, H - 40, 210, sun);
        int ink = Color.parseColor("#2b1830");
        brand(c, Color.parseColor("#8a3b63"));
        c.drawText("Buen día ✦", 52, 190, text(ink, 52, true));
        c.drawText(time, 44, 400, text(ink, 210, true));
        c.drawText(fit(what, text(ink, 36, false), W - 120), 54, 480, text(ink, 36, false));
        return toJpeg(out);
    }

    static byte[] toJpeg(Bitmap b) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.JPEG, 88, o);
        b.recycle();
        return o.toByteArray();
    }

    /** Captura PNG → JPEG más liviano para Telegram. */
    static byte[] toJpeg(byte[] png, int maxW) {
        Bitmap b = decode(png);
        if (b == null) return png;
        if (b.getWidth() > maxW) {
            Bitmap s = Bitmap.createScaledBitmap(b, maxW, Math.round(b.getHeight() * maxW / (float) b.getWidth()), true);
            b.recycle();
            b = s;
        }
        return toJpeg(b);
    }

    /** Aviso simple: ícono grande, título y detalle sobre el color de Mochi TV. */
    static byte[] simple(String emoji, String title, String detail, byte[] avatarImg, boolean dark) {
        Bitmap out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint bg = new Paint();
        bg.setShader(new LinearGradient(0, 0, W, H, dark ? Color.parseColor("#2a1d33") : Color.parseColor("#ffe3ee"),
                dark ? Color.parseColor("#3d2a4a") : Color.parseColor("#e9ddff"), Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, bg);
        int ink = dark ? Color.parseColor("#f8e8f1") : Color.parseColor("#2b1a24");
        brand(c, dark ? Color.parseColor("#ff9cc2") : Color.parseColor("#a2405c"));
        Bitmap av = decode(avatarImg);
        if (av != null) { avatar(c, av, 170, H / 2f + 20, 110, dark ? Color.parseColor("#ff9cc2") : Color.WHITE); av.recycle(); }
        else c.drawText(emoji, 80, H / 2f + 70, text(ink, 170, false));
        float x = 330;
        Paint t = text(ink, 64, true);
        c.drawText(fit(title, t, W - x - 50), x, H / 2f, t);
        Paint d = text(dark ? Color.parseColor("#d6bfd0") : Color.parseColor("#6e5563"), 34, false);
        c.drawText(fit(detail, d, W - x - 50), x, H / 2f + 62, d);
        return toJpeg(out);
    }
}
