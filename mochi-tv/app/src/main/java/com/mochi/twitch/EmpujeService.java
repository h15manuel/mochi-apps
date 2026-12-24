package com.mochi.twitch;

import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

/** Google despierta a Mochi TV por aquí. El mensaje no trae nada que mostrar: solo que hay que ir a buscar a Casa. */
public class EmpujeService extends FirebaseMessagingService {
    @Override public void onNewToken(String token) { Empuje.token(getApplicationContext(), token); }

    /** Android deja unos 20 s de trabajo. Si no alcanza, RecogerJob lo termina: el aviso sigue guardado en el conector. */
    @Override public void onMessageReceived(RemoteMessage m) {
        if (!"casa".equals(m.getData().get("t"))) return;
        String prueba = m.getData().get("p");
        if (prueba != null) { Empuje.volvio(getApplicationContext(), prueba); return; }
        if (!Transport.get(this).casa.recoger(17_000)) RecogerJob.pronto(getApplicationContext());
    }

    /** Google botó mensajes viejos: igual puede haber avisos esperando. */
    @Override public void onDeletedMessages() { RecogerJob.pronto(getApplicationContext()); }
}
