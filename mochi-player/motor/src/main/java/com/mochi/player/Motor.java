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

    /** Respuesta de {@link #reproducirAnime}, siempre en el hilo principal. */
    public interface AlAbrir { void listo(boolean abierto, String motivo); }

    /**
     * «Reproducir» de la ficha: busca en AnimeAV1 el capítulo [numero] de la serie [mal] (MyAnimeList) y lo abre en el
     * reproductor de siempre, como un aviso o un enlace. Usa la red en otro hilo. Si AnimeAV1 no lo tiene o no hay
     * certeza de que sea esa serie, no abre nada y dice por qué.
     */
    public static void reproducirAnime(Context c, long mal, int numero, AlAbrir r) {
        final Context app = c.getApplicationContext();
        final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
        new Thread(() -> {
            try {
                String u = AnimeAv1.enlacePorMal(mal, numero, () -> { });
                h.post(() -> {
                    app.startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(u)).setClass(app, PlayerActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    r.listo(true, null);
                });
            } catch (Catalog.CatalogException e) {
                h.post(() -> r.listo(false, e.getMessage()));
            } catch (Exception e) {
                h.post(() -> r.listo(false, "No pude abrirlo en AnimeAV1"));
            }
        }, "reproducir-anime").start();
    }
}
