package com.mochi.player;

/** Qué acepta la puerta interna de {@link Preferencias}. Sin nada de Android, para probarlo en PreferenciasTest. */
final class ReglasPreferencias {
    private ReglasPreferencias() { }

    static final String SUB = "SUB", DUB = "DUB";
    static final String AUDIO_LEER = "audio_leer", AUDIO_PONER = "audio_poner", MONITOR_LEER = "monitor_leer", MONITOR_PONER = "monitor_poner";

    /** Solo claves de audio conocidas: «av1_audio» o «audio_<sitio>». */
    static boolean prefValida(String pref) { return pref != null && pref.matches("av1_audio|audio_[a-z0-9_]{1,24}"); }

    static boolean paginasValida(String v) { return "auto".equals(v) || "si".equals(v) || "no".equals(v); }

    static boolean audioValido(String v) { return SUB.equals(v) || DUB.equals(v); }

    /**
     * ¿Se acepta este pedido tal como viene?
     * @param hayExtras si vino el paquete de datos; @param hayValor si trae «v»; @param texto el «v» como texto (audio)
     */
    static boolean valido(String metodo, String arg, boolean hayExtras, boolean hayValor, String texto) {
        if (metodo == null) return false;
        switch (metodo) {
            case AUDIO_LEER: return prefValida(arg);
            case AUDIO_PONER: return prefValida(arg) && hayExtras && audioValido(texto);
            case MONITOR_LEER: return true;
            case MONITOR_PONER: return hayExtras && hayValor;
            default: return false;
        }
    }
}
