package com.mochi.twitch;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.security.keystore.StrongBoxUnavailableException;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;

/**
 * 5.5: Mochi TV como administradora del Puente directo (docs/PUENTE-DIRECTO.md).
 *
 * - La llave de Mamá (ECDSA P-256) vive en el Android Keystore del celular (StrongBox si hay) y no se puede sacar.
 *   Su parte pública se carga una vez en el conector (secreto MOCHI_PUENTE_MAMA_PUB de GitHub).
 * - Por cada tele con permiso, firma un boleto de 48 h con la llave pública de la tele, el conector, la lista de
 *   apps que Claude puede abrir y si es la tele por defecto. Se renueva solo con el pulso de la tele.
 * - Veto: «Claude puede manejar esta tele» apagado → `set claude=false` + `puente_off` en la tele, y se deja de
 *   renovar. PuenteProvider también lo revisa, así que tampoco pasa por el camino del celular.
 */
final class PuenteMama {
    private static final String ALIAS = "mochi_mama_puente";
    private static final String PREFS = "puente_directo";
    private static final long DURA = 48 * 3600, RENOVAR_SI_QUEDA = 36 * 3600;
    /** Apps que Claude puede abrir si Nacho no eligió otras (las que pidió el 20/12). */
    static final String[] APPS_BASE = {"tv.twitch.android.app", "tv.pluto.android", "org.smarttube.stable",
            "com.mochi.player", "com.mochi.tube", "com.mochy.mochymusic", "com.casita.box"};
    /** Las apps que el conector sabe manejar: solo su ficha muestra «Control por IA» (TMPlayer parte apagado). */
    static final java.util.List<String> APPS_IA = java.util.Arrays.asList("tv.twitch.android.app", "tv.pluto.android", "org.smarttube.stable",
            "com.mochi.player", "com.mochi.tube", "com.mochy.mochymusic", "com.tmplayer", "com.casita.box");
    /** Mochi Player viejo: ya no existe; si quedó en una lista guardada, no cuenta. */
    private static final String APP_MUERTA = "com.casita.player";

    private PuenteMama() { }

    private static SharedPreferences p(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    // ── llave de Mamá ───────────────────────────────────────────────────────
    private static KeyStore ks() throws Exception {
        KeyStore k = KeyStore.getInstance("AndroidKeyStore");
        k.load(null);
        return k;
    }

    static synchronized String mamaPub() throws Exception {
        KeyStore k = ks();
        if (!k.containsAlias(ALIAS)) {
            try { generar(true); } catch (StrongBoxUnavailableException e) { generar(false); }
            Bitacora.i("PUENTE", "Llave de Mamá del Puente directo creada");
        }
        String pub = Base64.encodeToString(k.getCertificate(ALIAS).getPublicKey().getEncoded(), Base64.NO_WRAP | Base64.URL_SAFE | Base64.NO_PADDING);
        android.util.Log.i("MochiPuente", "MAMA_PUB=" + pub);   // es pública: así se puede leer por adb para cargarla en el conector
        return pub;
    }

    private static void generar(boolean strongbox) throws Exception {
        KeyPairGenerator g = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore");
        KeyGenParameterSpec.Builder b = new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(new ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256);
        if (strongbox) b.setIsStrongBoxBacked(true);
        g.initialize(b.build());
        g.generateKeyPair();
    }

    static String firmar(String texto) throws Exception {
        mamaPub();   // crea la llave si todavía no existe
        Signature s = Signature.getInstance("SHA256withECDSA");
        s.initSign((PrivateKey) ks().getKey(ALIAS, null));
        s.update(texto.getBytes("UTF-8"));
        return Base64.encodeToString(derToP1363(s.sign()), Base64.NO_WRAP | Base64.URL_SAFE | Base64.NO_PADDING);
    }

    /** DER (SEQUENCE{INTEGER r, INTEGER s}) → r‖s de 32 bytes cada uno (lo que pide WebCrypto). */
    static byte[] derToP1363(byte[] der) {
        int i = 0;
        if (der[i++] != 0x30) throw new IllegalArgumentException("firma DER inválida");
        if ((der[i++] & 0xff) == 0x81) i++;
        byte[] out = new byte[64];
        for (int part = 0; part < 2; part++) {
            if (der[i++] != 0x02) throw new IllegalArgumentException("firma DER inválida");
            int n = der[i++] & 0xff, start = i, count = n;
            while (count > 32 && der[start] == 0) { start++; count--; }
            if (count > 32) throw new IllegalArgumentException("firma DER inválida");
            System.arraycopy(der, start, out, part * 32 + (32 - count), count);
            i += n;
        }
        return out;
    }

    // ── ajustes por tele ───────────────────────────────────────────────────
    static String conector(Context c) { return p(c).getString("host", ""); }
    static void setConector(Context c, String host) {
        String h = host.trim().toLowerCase(java.util.Locale.ROOT).replaceAll("^https?://", "").replaceAll("[/?#].*$", "");
        if (!h.isEmpty() && !h.matches("[a-z0-9.-]{4,100}")) throw new IllegalArgumentException("Dirección inválida");
        p(c).edit().putString("host", h).apply();
    }
    /** El veto. Por defecto apagado: el Puente directo se da tele por tele. */
    static boolean claude(Context c, String slot) { return p(c).getBoolean("claude@" + slot, false); }
    /** Vetada = el interruptor «Claude puede manejar esta tele» está apagado. 5.10: vale igual por los dos caminos, también si
     *  nunca se tocó (antes, sin elegir nada, el camino del celular dejaba pasar todo aunque la pantalla lo mostrara apagado). */
    static boolean vetada(Context c, String slot) { return !claude(c, slot); }
    static boolean esDefecto(Context c, String slot) { return slot.equals(p(c).getString("defecto", "")); }
    static void setDefecto(Context c, String slot) { p(c).edit().putString("defecto", slot).apply(); }

    static java.util.List<String> apps(Context c, String slot) {
        java.util.List<String> out = new java.util.ArrayList<>();
        try {
            String raw = p(c).getString("apps@" + slot, null);
            if (raw == null) { for (String a : APPS_BASE) out.add(a); return out; }
            JSONArray a = new JSONArray(raw);
            for (int i = 0; i < a.length(); i++) if (!out.contains(a.getString(i)) && !APP_MUERTA.equals(a.getString(i))) out.add(a.getString(i));   // nada se agrega solo
        } catch (Exception ignored) { }
        return out;
    }
    static void setApps(Context c, String slot, java.util.List<String> apps) {
        JSONArray a = new JSONArray();
        for (String s : apps) if (s.matches("[A-Za-z0-9_.]{3,60}")) a.put(s);
        p(c).edit().putString("apps@" + slot, a.toString()).putBoolean("falta@" + slot, true).apply();
    }

    /** Id corto y estable de la tele para el conector (no usa el nombre: puede cambiar). */
    private static String teleId(Context c, String slot) {
        String id = p(c).getString("id@" + slot, null);
        if (id == null) {
            byte[] r = new byte[6];
            new java.security.SecureRandom().nextBytes(r);
            StringBuilder b = new StringBuilder("t");
            for (byte x : r) b.append(String.format("%02x", x));
            id = b.toString();
            p(c).edit().putString("id@" + slot, id).apply();
        }
        return id;
    }

    private static synchronized long siguienteN(Context c) {
        long n = Math.max(p(c).getLong("n", 0), System.currentTimeMillis() / 1000) + 1;   // solo sube, aun si se borran los datos
        p(c).edit().putLong("n", n).commit();
        return n;
    }

    // ── acciones (en un hilo de fondo: hablan con la tele) ─────────────────
    /** Da el permiso: Claude puede manejar esta tele por el Puente directo (y por el celular). */
    static String encender(Context c, String slot) throws Exception {
        if (conector(c).isEmpty()) throw new IllegalStateException("Falta la dirección del conector de Mochi Puente");
        Transport t = Transport.get(c);
        t.callOn(slot, "set", new JSONObject().put("claude", true));
        p(c).edit().putBoolean("claude@" + slot, true).apply();
        if (p(c).getString("defecto", "").isEmpty()) setDefecto(c, slot);
        firmarPara(c, slot);
        Bitacora.i("PUENTE", "Claude puede manejar " + t.deviceName(slot) + " (Puente directo)");
        return "Claude puede manejar " + t.deviceName(slot);
    }

    /** El veto: Claude deja de manejar esta tele por los dos caminos. */
    static String apagar(Context c, String slot) throws Exception {
        p(c).edit().putBoolean("claude@" + slot, false).apply();   // primero aquí: PuenteProvider ya no deja pasar nada
        Transport t = Transport.get(c);
        String nombre = t.deviceName(slot);
        try {
            t.callOn(slot, "set", new JSONObject().put("claude", false));
            t.callOn(slot, "puente_off", new JSONObject());
        } catch (Exception e) {
            Bitacora.w("PUENTE", "No pude avisarle a " + nombre + ": " + e.getMessage() + " (su boleto vence solo en ≤ 48 h)");
            return "Listo aquí. " + nombre + " no respondió: su permiso vence solo en 48 horas.";
        }
        Bitacora.i("PUENTE", "Claude ya no maneja " + nombre);
        return "Claude ya no maneja " + nombre;
    }

    /** Firma y entrega un boleto nuevo a la tele. */
    static void firmarPara(Context c, String slot) throws Exception {
        Transport t = Transport.get(c);
        Transport.Result r = t.callOn(slot, "puente_pub", new JSONObject());
        String pub = r.json == null ? "" : r.json.optString("pub");
        if (pub.isEmpty()) throw new IllegalStateException("La tele no tiene Puente directo (necesita Mochi Hija 3.5)");
        long ahora = System.currentTimeMillis() / 1000;
        JSONArray apps = new JSONArray();
        for (String a : apps(c, slot)) apps.put(a);
        String nombre = t.deviceName(slot).replaceAll("[\\u0000-\\u001f<>\"`]", "");
        JSONObject b = new JSONObject().put("v", 1).put("n", siguienteN(c)).put("tele", teleId(c, slot))
                .put("nombre", nombre.length() > 40 ? nombre.substring(0, 40) : nombre).put("pub", pub)
                .put("defecto", esDefecto(c, slot)).put("apps_ok", apps).put("host", conector(c))
                .put("desde", ahora - 60).put("hasta", ahora + DURA);
        String b64 = Base64.encodeToString(b.toString().getBytes("UTF-8"), Base64.NO_WRAP | Base64.URL_SAFE | Base64.NO_PADDING);
        t.callOn(slot, "puente_boleto", new JSONObject().put("boleto", b64).put("firma", firmar(b64)));
        SharedPreferences.Editor e = p(c).edit().putLong("hasta@" + slot, ahora + DURA);
        // si mientras tanto cambió la lista, sigue faltando avisarle
        if (apps.toString().equals(new JSONArray(apps(c, slot)).toString())) e.remove("falta@" + slot);
        e.apply();
        Bitacora.i("PUENTE", "Boleto nuevo para " + t.deviceName(slot) + " (48 h)");
    }

    /** 5.11: borra todo lo de Claude de una tele quitada (permiso, apps, id, boleto y si era la por defecto). */
    static void olvidar(Context c, String slot) {
        SharedPreferences.Editor e = p(c).edit();
        for (String k : new String[] {"claude@", "apps@", "id@", "hasta@", "falta@"}) e.remove(k + slot);
        if (slot.equals(p(c).getString("defecto", ""))) e.remove("defecto");
        e.apply();
    }

    /** Con cada pulso de la tele: si el permiso sigue dado y al boleto le queda poco, uno nuevo.
     *  5.11: si aquí está vetada pero la tele dice que sigue con permiso (el aviso no le llegó), se le repite. */
    static void alPulso(Context c, String slot, JSONObject puente) {
        if (puente != null && vetada(c, slot) && (puente.optBoolean("on") || puente.optBoolean("conectada"))) {
            new Thread(() -> {
                try { Transport t = Transport.get(c); t.callOn(slot, "set", new JSONObject().put("claude", false)); t.callOn(slot, "puente_off", new JSONObject()); Bitacora.i("PUENTE", "Repetí el veto a " + t.deviceName(slot)); }
                catch (Exception e) { Bitacora.w("PUENTE", "No pude repetir el veto: " + e.getMessage()); }
            }, "puente-veto").start();
            return;
        }
        if (puente == null || !claude(c, slot) || conector(c).isEmpty()) return;
        long ahora = System.currentTimeMillis() / 1000;
        long hasta = puente.optLong("hasta");
        // 5.14: si un cambio de apps no le llegó (tele apagada), se le manda con el primer pulso
        if (!p(c).getBoolean("falta@" + slot, false) && hasta - ahora > RENOVAR_SI_QUEDA && puente.optBoolean("claude", true)) return;
        new Thread(() -> {
            try { firmarPara(c, slot); }
            catch (Exception e) { Bitacora.w("PUENTE", "No pude renovar el boleto: " + e.getMessage()); }
        }, "puente-renovar").start();
    }

    /** Si cambian las apps o la tele por defecto, la tele necesita un boleto nuevo. */
    static void refirmarTodas(Context c) {
        new Thread(() -> {
            for (Transport.Dev d : Transport.get(c).devices()) if (claude(c, d.slot))
                try { firmarPara(c, d.slot); } catch (Exception e) { Bitacora.w("PUENTE", d.name + ": " + e.getMessage()); }
        }, "puente-refirmar").start();
    }
}
