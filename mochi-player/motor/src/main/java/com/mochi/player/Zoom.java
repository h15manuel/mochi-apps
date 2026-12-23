package com.mochi.player;

/** 5.2 (celular): ampliar la imagen con dos dedos, alrededor de donde están, y moverla con uno. Solo la cuenta: sin vistas. */
final class Zoom {
    static final float MAX = 4f;
    float z = 1f, x, y;   // cuánto se amplía y cuánto se corre del centro (px)

    boolean activo() { return z > 1.01f; }
    void quitar() { z = 1f; x = y = 0; }

    /** Pellizco: factor desde el último aviso; (fx, fy) el centro de los dedos medido desde el centro de la pantalla. */
    void pellizcar(float factor, float fx, float fy) {
        float n = Math.max(1f, Math.min(MAX, z * factor)), r = n / z;
        x = fx - (fx - x) * r; y = fy - (fy - y) * r;   // lo que está bajo los dedos no se mueve
        z = n;
    }
    void mover(float dx, float dy) { x += dx; y += dy; }

    /** Al soltar: cerca del tamaño normal vuelve a él, y cerca de llenar la pantalla, la llena justa. true = la llena. */
    boolean asentar(float llenar) {
        if (z < 1.06f) { quitar(); return false; }
        if (llenar > 1.02f && Math.abs(z / llenar - 1f) < 0.07f) { z = llenar; return true; }
        return false;
    }
    /** Que no se vaya de la pantalla: vw, vh el video sin ampliar; w, h la pantalla. */
    void limitar(float vw, float vh, float w, float h) {
        float mx = Math.max(0, (vw * z - w) / 2), my = Math.max(0, (vh * z - h) / 2);
        x = Math.max(-mx, Math.min(mx, x)); y = Math.max(-my, Math.min(my, y));
    }
}
