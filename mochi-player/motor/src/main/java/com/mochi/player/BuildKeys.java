package com.mochi.player;

/** Claves puestas al compilar. La de TMDB es la misma del núcleo: una sola para toda la app. */
final class BuildKeys {
    private BuildKeys() { }
    static final String TMDB = com.mochi.nucleo.BuildConfig.TMDB_KEY;
    static final String FUENTE_QA = BuildConfig.FUENTE_QA;
}
