package com.mochi.pavlok;

import android.app.Notification;
import android.content.Context;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Qué apps son de mensajería: las conocidas y cualquiera que mande notificaciones tipo chat. */
public class Mensajeria {
    static final Set<String> CONOCIDAS = new HashSet<>(Arrays.asList(
        "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "org.telegram.messenger.web", "org.telegram.messenger.beta",
        "org.telegram.plus", "org.thunderdog.challegram", "org.thoughtcrime.securesms", "com.facebook.orca", "com.facebook.mlite",
        "com.instagram.android", "com.google.android.apps.messaging", "com.samsung.android.messaging", "com.discord", "com.Slack",
        "jp.naver.line.android", "com.viber.voip", "com.microsoft.teams", "com.snapchat.android", "com.google.android.apps.dynamite",
        "ch.threema.app", "im.vector.app", "com.wire", "com.kakao.talk", "com.tencent.mm", "com.skype.raider", "com.skype.m2"));

    static boolean es(Context c, String pkg) {
        return pkg != null && (CONOCIDAS.contains(pkg) || Datos.p(c).getStringSet("mensajeria", new HashSet<>()).contains(pkg));
    }

    /** Si la notificación es un chat (estilo mensajes o categoría mensaje), recuerda la app como de mensajería. */
    static boolean detectar(Context c, String pkg, Notification n) {
        boolean chat = n.extras.getParcelableArray(Notification.EXTRA_MESSAGES) != null || Notification.CATEGORY_MESSAGE.equals(n.category);
        if (chat && !CONOCIDAS.contains(pkg)) {
            Set<String> s = new HashSet<>(Datos.p(c).getStringSet("mensajeria", new HashSet<>()));
            if (s.add(pkg)) Datos.p(c).edit().putStringSet("mensajeria", s).apply();
        }
        return chat || CONOCIDAS.contains(pkg);
    }
}
