package com.mochi.twitch.tele;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.ByteArrayOutputStream;

/** Achica la captura de la pantalla: PNG → JPEG liviano. */
final class Cards {
    private Cards() { }

    static Bitmap decode(byte[] data) { return data == null ? null : BitmapFactory.decodeByteArray(data, 0, data.length); }

    static byte[] toJpeg(Bitmap b) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.JPEG, 88, o);
        b.recycle();
        return o.toByteArray();
    }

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
}
