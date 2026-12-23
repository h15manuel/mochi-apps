package com.mochi.player;

import android.content.Context;
import android.content.Intent;

/** Lo único que las pantallas (:app) conocen del motor. El resto del paquete es interno. */
public final class Motor {
    private Motor() { }

    /**
     * Portada anterior del reproductor (listas IPTV, cartelera, anime y enlaces). Provisional: se retira en la etapa 5,
     * cuando Explorar y Biblioteca reemplacen cada parte y estén probadas.
     */
    public static void abrirPortada(Context c) { c.startActivity(new Intent(c, PlayerActivity.class)); }
}
