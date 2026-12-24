package com.mochi.ebook;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Alarma del automático de luz: ajusta la calidez del tramo y programa la siguiente. */
public class LightAlarm extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        Light.applySchedule(c);
    }
}
