package com.casita.player;

import android.graphics.Bitmap;
import io.nayuki.qrcodegen.QrCode;

/** Código QR de un enlace (para comprar en el teléfono lo que se eligió en la tele). Usa el generador de Nayuki (MIT). */
final class Qr {
    private Qr() { }

    /** Bitmap cuadrado de unos px de lado, negro sobre blanco con borde (zona tranquila de 4 módulos). */
    static Bitmap of(String text, int px) {
        QrCode q = QrCode.encodeText(text, QrCode.Ecc.MEDIUM);
        int border = 4, n = q.size + border * 2;
        int scale = Math.max(1, px / n);
        int side = n * scale;
        int[] pix = new int[side * side];
        for (int y = 0; y < side; y++) {
            int my = y / scale - border;
            for (int x = 0; x < side; x++) {
                int mx = x / scale - border;
                boolean dark = mx >= 0 && my >= 0 && mx < q.size && my < q.size && q.getModule(mx, my);
                pix[y * side + x] = dark ? 0xFF000000 : 0xFFFFFFFF;
            }
        }
        return Bitmap.createBitmap(pix, side, side, Bitmap.Config.RGB_565);
    }
}
