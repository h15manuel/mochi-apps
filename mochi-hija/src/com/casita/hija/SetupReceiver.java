package com.casita.hija;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

/**
 * Carga o cambia las claves por ADB (solo el shell puede mandarlo: está protegido con el permiso DUMP).
 * adb shell am broadcast -n com.casita.hija/.SetupReceiver --es telegram_token … --es mailbox_key … \
 *     --el mailbox_channel … --el owner_chat … --es twitch_client_id … --es twitch_client_secret …
 *     [--es kick_client_id … --es kick_client_secret …] [--es shizuku_auth … (código de automatización de Shizuku)] [--ez pieza_mode true --ez memory_guard true --es device_name "TV-Box pieza"]
 * Solo se cambia lo que venga; lo demás queda igual.
 */
public class SetupReceiver extends BroadcastReceiver {
    private static final String[] TEXT = {"telegram_token", "mailbox_key", "twitch_client_id", "twitch_client_secret", "eventsub_refresh_token",
            "kick_client_id", "kick_client_secret", "shizuku_auth"};
    /** Ajustes del aparato (no son claves) que conviene dejar listos al instalar: --ez pieza_mode true, --es device_name … */
    private static final String[] CFG_BOOL = {"pieza_mode", "memory_guard", "share_streams"};
    private static final String[] CFG_TEXT = {"device_name"};
    private static final String[] NUMS = {"mailbox_channel", "owner_chat"};

    @Override
    public void onReceive(Context ctx, Intent i) {
        Bundle b = i.getExtras();
        if (b == null) { setResultData("sin datos"); return; }
        Core core = HijaService.core;
        Store store = core != null ? core.store : new Store(ctx);
        StringBuilder done = new StringBuilder();
        synchronized (store) {
            try {
                for (String k : TEXT) if (b.containsKey(k)) { store.secrets.put(k, b.getString(k, "")); done.append(k).append(' '); }
                for (String k : NUMS) if (b.containsKey(k)) { store.secrets.put(k, b.getLong(k, 0)); done.append(k).append(' '); }
                for (String k : CFG_BOOL) if (b.containsKey(k)) { store.setCfg(k, b.getBoolean(k, false)); done.append(k).append(' '); }
                for (String k : CFG_TEXT) if (b.containsKey(k)) {
                    String v = String.valueOf(b.getString(k, "")).replaceAll("[\\p{Cntrl}]", "").trim();
                    store.setCfg(k, v.length() > 40 ? v.substring(0, 40) : v);
                    done.append(k).append(' ');
                }
            } catch (Exception e) { setResultData("error: " + e); return; }
            store.saveSecrets();
        }
        Log.i("CLAVES", "Cambiadas por ADB: " + done);   // nunca los valores
        setResultData("ok: " + done.toString().trim());
    }
}
