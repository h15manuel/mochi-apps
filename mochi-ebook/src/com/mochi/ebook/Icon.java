package com.mochi.ebook;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import java.util.HashMap;

/**
 * Iconos de línea negra dibujados con trazos en una cuadrícula de 24×24 (sin recursos ni librerías).
 * Mini lenguaje: M L H V Q C Z (absolutos), O cx cy r (círculo), R l t r b (rectángulo),
 * U l t r b radio (rectángulo redondeado), A cx cy r inicio barrido (arco). Lo que va tras «|» se rellena.
 */
final class Icon extends Drawable {
    private static final HashMap<String, String> SRC = new HashMap<>();
    private static final HashMap<String, Path[]> CACHE = new HashMap<>();

    static {
        SRC.put("home", "M3 11 L12 3.5 L21 11 M5.5 9.2 V20.5 H18.5 V9.2 M10 20.5 V14.5 H14 V20.5");
        SRC.put("folder", "M3 6.5 Q3 5 4.5 5 H9.5 L11.5 7.5 H19.5 Q21 7.5 21 9 V17.5 Q21 19 19.5 19 H4.5 Q3 19 3 17.5 Z");
        SRC.put("apps", "U4 4 10 10 1.5 U14 4 20 10 1.5 U4 14 10 20 1.5 U14 14 20 20 1.5");
        SRC.put("tune", "M3.5 6 H20.5 M3.5 12 H20.5 M3.5 18 H20.5|O9 6 2.6 O15.5 12 2.6 O7 18 2.6");
        SRC.put("file", "M6 3 H14 L19 8 V21 H6 Z M14 3 V8 H19");
        SRC.put("pdf", "M6 3 H14 L19 8 V21 H6 Z M14 3 V8 H19 M9 12 H16 M9 15 H16 M9 18 H13");
        SRC.put("book", "M12 6.5 Q8 4.3 3 5 V19 Q8 18.3 12 20 Q16 18.3 21 19 V5 Q16 4.3 12 6.5 Z M12 6.5 V20");
        SRC.put("image", "U3 5 21 19 1.5 M3 17 L9 11 L13.5 15.5 L16 13 L21 17.5|O15.5 9 1.6");
        SRC.put("manga", "U3 3 21 21 1.5 M3 10.5 H21 M12.5 3 V10.5 M10 10.5 L7.5 21");
        SRC.put("music", "M9 17.5 V5.5 L20 3.5 V15.5|O6.5 17.5 2.6 O17.5 15.5 2.6");
        SRC.put("prev", "M6 5 V19|M19 5.5 L9 12 L19 18.5 Z");
        SRC.put("next", "M18 5 V19|M5 5.5 L15 12 L5 18.5 Z");
        SRC.put("play", "|M8 4.8 L19.5 12 L8 19.2 Z");
        SRC.put("pause", "|R6.5 5 10.5 19 R13.5 5 17.5 19");
        SRC.put("wifi", "A12 19.5 15 -135 90 A12 19.5 10 -135 90 A12 19.5 5 -135 90|O12 19.5 1.4");
        SRC.put("wifioff", "A12 19.5 15 -135 90 A12 19.5 10 -135 90 A12 19.5 5 -135 90 M3.5 3.5 L20.5 20.5|O12 19.5 1.4");
        SRC.put("search", "O10.5 10.5 6.5 M15.5 15.5 L21 21");
        SRC.put("up", "M12 19.5 V5 M6 11 L12 5 L18 11");
        SRC.put("sort", "M4 6.5 H20 M4 12 H15 M4 17.5 H10");
        SRC.put("eye", "M2 12 Q12 2.5 22 12 Q12 21.5 2 12 Z O12 12 3");
        SRC.put("back", "M15 4.5 L7.5 12 L15 19.5");
        SRC.put("chevron", "M9 4.5 L16.5 12 L9 19.5");
        SRC.put("left", "M15 4.5 L7.5 12 L15 19.5");
        SRC.put("right", "M9 4.5 L16.5 12 L9 19.5");
        SRC.put("sd", "M8.5 3 H18 Q19 3 19 4 V20 Q19 21 18 21 H6 Q5 21 5 20 V6.5 Z M10 3.5 V7.5 M13 3.5 V7.5 M16 3.5 V7.5");
        SRC.put("close", "M5.5 5.5 L18.5 18.5 M18.5 5.5 L5.5 18.5");
        SRC.put("grid", "R4 4 10 10 R14 4 20 10 R4 14 10 20 R14 14 20 20");
        SRC.put("list", "M8.5 6.5 H20 M8.5 12 H20 M8.5 17.5 H20|O4.5 6.5 1.2 O4.5 12 1.2 O4.5 17.5 1.2");
        SRC.put("sun", "O12 12 4 M12 2.5 V5 M12 19 V21.5 M2.5 12 H5 M19 12 H21.5 M5.3 5.3 L7 7 M17 17 L18.7 18.7 M5.3 18.7 L7 17 M17 7 L18.7 5.3");
        SRC.put("gear", "O12 12 3 M12 2.5 V5.5 M12 18.5 V21.5 M2.5 12 H5.5 M18.5 12 H21.5 M5.3 5.3 L7.4 7.4 M16.6 16.6 L18.7 18.7 M5.3 18.7 L7.4 16.6 M16.6 7.4 L18.7 5.3 O12 12 7");
        SRC.put("zip", "M6 3 H14 L19 8 V21 H6 Z M14 3 V8 H19 M10 5 V7 M10 9 V11 M10 13 V15|R9 16 11.5 19");
        SRC.put("video", "U3 6 16 18 1.5 M16 10 L21 7 V17 L16 14");
        SRC.put("text", "M6 3 H14 L19 8 V21 H6 Z M14 3 V8 H19 M9 11.5 H16 M9 14.5 H16 M9 17.5 H16");
        SRC.put("apk", "U5 8 19 20 2 M8.5 8 Q8.5 4 12 4 Q15.5 4 15.5 8 M9.5 12.5 V13 M14.5 12.5 V13");
        SRC.put("minus", "M5 12 H19");
        SRC.put("plus", "M5 12 H19 M12 5 V19");
        SRC.put("recents", "U5 5 19 19 2");
        SRC.put("shot", "U3 7 21 19 2 M8 7 L9.5 4.5 H14.5 L16 7 O12 13 3.5");
        SRC.put("light", "M9 18 H15 M10 21 H14 M12 3 Q6.5 3 6.5 8.5 Q6.5 11.5 9 13.5 V15.5 H15 V13.5 Q17.5 11.5 17.5 8.5 Q17.5 3 12 3 Z");
        SRC.put("star", "M12 3 L14.6 8.8 L21 9.4 L16.2 13.6 L17.6 20 L12 16.7 L6.4 20 L7.8 13.6 L3 9.4 L9.4 8.8 Z");
    }

    private final Path[] paths; // [trazo, relleno]
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String name;
    /** Solo para "battery": 0..100; charging dibuja un rayo. */
    int level = -1;
    boolean charging;

    Icon(String name) {
        this.name = name;
        Path[] p = CACHE.get(name);
        if (p == null) {
            String s = SRC.get(name);
            if (s == null) s = "";
            int bar = s.indexOf('|');
            p = new Path[]{parse(bar < 0 ? s : s.substring(0, bar)), bar < 0 ? null : parse(s.substring(bar + 1))};
            CACHE.put(name, p);
        }
        paths = p;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setStrokeWidth(1.9f);
        fill.setStyle(Paint.Style.FILL);
        setColor(Ui.INK);
    }

    Icon color(int c) { setColor(c); return this; }

    void setColor(int c) {
        stroke.setColor(c);
        fill.setColor(c);
        invalidateSelf();
    }

    private static Path parse(String s) {
        Path p = new Path();
        String[] t = s.trim().isEmpty() ? new String[0] : s.trim().split("\\s+");
        int i = 0;
        float cx = 0, cy = 0;
        while (i < t.length) {
            String tok = t[i++];
            char c = tok.charAt(0);
            String rest = tok.substring(1);
            // El número puede ir pegado a la letra («M3»).
            java.util.ArrayList<Float> n = new java.util.ArrayList<>();
            if (!rest.isEmpty()) n.add(Float.parseFloat(rest));
            int need;
            switch (c) {
                case 'M': case 'L': need = 2; break;
                case 'H': case 'V': need = 1; break;
                case 'Q': need = 4; break;
                case 'C': need = 6; break;
                case 'O': need = 3; break;
                case 'R': need = 4; break;
                case 'U': need = 5; break;
                case 'A': need = 5; break;
                default: need = 0;
            }
            while (n.size() < need && i < t.length) n.add(Float.parseFloat(t[i++]));
            switch (c) {
                case 'M': p.moveTo(cx = n.get(0), cy = n.get(1)); break;
                case 'L': p.lineTo(cx = n.get(0), cy = n.get(1)); break;
                case 'H': p.lineTo(cx = n.get(0), cy); break;
                case 'V': p.lineTo(cx, cy = n.get(0)); break;
                case 'Q': p.quadTo(n.get(0), n.get(1), cx = n.get(2), cy = n.get(3)); break;
                case 'C': p.cubicTo(n.get(0), n.get(1), n.get(2), n.get(3), cx = n.get(4), cy = n.get(5)); break;
                case 'Z': p.close(); break;
                case 'O': p.addCircle(n.get(0), n.get(1), n.get(2), Path.Direction.CW); break;
                case 'R': p.addRect(n.get(0), n.get(1), n.get(2), n.get(3), Path.Direction.CW); break;
                case 'U': p.addRoundRect(new RectF(n.get(0), n.get(1), n.get(2), n.get(3)), n.get(4), n.get(4), Path.Direction.CW); break;
                case 'A': {
                    float r = n.get(2);
                    p.addArc(new RectF(n.get(0) - r, n.get(1) - r, n.get(0) + r, n.get(1) + r), n.get(3), n.get(4));
                    break;
                }
                default: break;
            }
        }
        return p;
    }

    @Override
    public void draw(Canvas c) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        float size = Math.min(b.width(), b.height());
        float sc = size / 24f;
        int save = c.save();
        c.translate(b.left + (b.width() - size) / 2f, b.top + (b.height() - size) / 2f);
        c.scale(sc, sc);
        if ("battery".equals(name)) {
            drawBattery(c);
        } else {
            c.drawPath(paths[0], stroke);
            if (paths[1] != null) c.drawPath(paths[1], fill);
        }
        c.restoreToCount(save);
    }

    private void drawBattery(Canvas c) {
        RectF body = new RectF(2, 7, 20, 17);
        c.drawRoundRect(body, 2, 2, stroke);
        c.drawRect(20.6f, 10, 22.4f, 14, fill);
        int lv = Math.max(0, Math.min(100, level));
        if (charging) {
            Path bolt = new Path();
            bolt.moveTo(12.5f, 8.2f);
            bolt.lineTo(7.5f, 12.6f);
            bolt.lineTo(11f, 12.6f);
            bolt.lineTo(9.5f, 15.8f);
            bolt.lineTo(14.5f, 11.4f);
            bolt.lineTo(11f, 11.4f);
            bolt.close();
            c.drawPath(bolt, fill);
        } else {
            float w = 14.4f * lv / 100f;
            if (w > 0) c.drawRect(3.8f, 8.8f, 3.8f + w, 15.2f, fill);
        }
    }

    @Override public int getIntrinsicWidth() { return Ui.dp(24); }
    @Override public int getIntrinsicHeight() { return Ui.dp(24); }
    @Override public void setAlpha(int a) { stroke.setAlpha(a); fill.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter cf) { stroke.setColorFilter(cf); fill.setColorFilter(cf); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
