package com.mochi.pavlok;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 1.3: la puerta de Mochi Puente para que tus IA (Claude, ChatGPT, Gemini) manejen Mochi Pavlok (regla MCP de las Mochi
 * Apps). Solo Mochi Puente (permiso de firma mochi + paquete), solo si activaste «Permitir que la IA controle esta app»,
 * y una lista cerrada de acciones de uso diario. La IA NUNCA da un zap: no hay acción para eso y aquí se rechaza.
 * Fase 1: estado, ver alarmas y reglas, avisar (vibrar o pitido), detener la alarma que suena y pausar los avisos.
 */
public class ProveedorIA extends ContentProvider {
    static final String PERMISO = "com.mochi.pavlok.permission.PUENTE", IA = "ia";
    private static final Set<String> METODOS = new HashSet<>(Arrays.asList("estado", "alarmas", "reglas", "avisar", "detener", "pausar"));
    private static long ultimoAviso;
    private static final long[] hora = new long[20];   // máx. 20 avisos por hora
    private static int iHora;

    /** Límite: 5 s entre avisos y 20 por hora (reloj de arranque: cambiar la hora no lo engaña). */
    private static synchronized boolean cupo() {
        long ya = android.os.SystemClock.elapsedRealtime();
        if (ultimoAviso != 0 && ya - ultimoAviso < 5000) return false;
        if (hora[iHora] != 0 && ya - hora[iHora] < 3600_000L) return false;
        ultimoAviso = ya; hora[iHora] = ya; iHora = (iHora + 1) % hora.length;
        return true;
    }

    static boolean permitida(Context c) { return Datos.p(c).getBoolean(IA, false); }
    static void permitir(Context c, boolean on) { Datos.poner(c, IA, on); }

    @Override public boolean onCreate() { return true; }

    @Override
    public Bundle call(String metodo, String arg, Bundle extras) {
        Bundle out = new Bundle();
        try {
            Context c = getContext();
            // Android no aplica android:permission a call(): se revisa aquí, junto con el paquete
            c.enforceCallingPermission(PERMISO, "Solo apps con la llave mochi");
            if (!"com.mochi.puente".equals(getCallingPackage())) throw new SecurityException("Solo Mochi Puente");
            if (!permitida(c)) throw new SecurityException("En Mochi Pavlok › Ajustes, activa «Permitir que la IA controle esta app»");
            if (!METODOS.contains(metodo)) throw new SecurityException("Acción no permitida: " + metodo);
            String raw = extras == null ? "{}" : extras.getString("args", "{}");
            if (raw.length() > 2000) throw new IllegalArgumentException("Pedido demasiado largo");
            JSONObject a = new JSONObject(raw);
            Pulsera p = Pulsera.de(c);
            JSONObject r;
            switch (metodo) {
                case "estado":
                    r = new JSONObject().put("conectada", p.lista()).put("bateria", p.bateria).put("pausa", Datos.pausa(c))
                        .put("sonando", p.sonando).put("nombre", Datos.nombre(c));
                    break;
                case "alarmas": {
                    JSONArray l = new JSONArray();
                    for (JSONObject x : Datos.alarmas(c))
                        l.put(new JSONObject().put("id", x.optLong("id")).put("hora", String.format(java.util.Locale.US, "%02d:%02d", x.optInt("hora"), x.optInt("minuto")))
                            .put("dias", Datos.textoDias(x.optInt("dias"))).put("nombre", recortar(x.optString("nombre"), 30)).put("activa", x.optBoolean("activa", true))
                            .put("vibracion", x.optInt("vib")).put("pitido", x.optInt("pit")).put("zap", x.optInt("zap")));
                    r = new JSONObject().put("alarmas", l);
                    break;
                }
                case "reglas": {   // sin remitentes ni palabras (privado)
                    JSONArray l = new JSONArray();
                    for (JSONObject x : Datos.reglas(c))
                        l.put(new JSONObject().put("id", x.optLong("id")).put("app", recortar(x.optString("app"), 60)).put("tipo", x.optString("tipo"))
                            .put("intensidad", x.optInt("intensidad")).put("veces", x.optInt("veces")).put("activa", x.optBoolean("activa", true)));
                    r = new JSONObject().put("reglas", l);
                    break;
                }
                case "avisar": {
                    String tipo = a.optString("tipo");
                    if (!tipo.equals("vibrar") && !tipo.equals("pitido")) throw new SecurityException("Solo vibrar o pitido (nunca zap)");
                    int intensidad = Math.max(5, Math.min(100, a.optInt("intensidad", 50)));
                    int veces = Math.max(1, Math.min(5, a.optInt("veces", 1)));
                    if (!p.lista()) throw new IllegalStateException("La pulsera no está conectada");
                    if (!cupo()) throw new IllegalStateException("Espera un poco: máximo un aviso cada 5 s y 20 por hora");
                    p.estimulo(tipo.equals("vibrar") ? "vibe" : "beep", intensidad, veces, "IA (Mochi Puente)");
                    Datos.anotar(c, "La IA mandó " + tipo + " " + intensidad + " %");
                    r = new JSONObject().put("ok", true).put("enviado", tipo + " " + intensidad + " % ×" + veces);
                    break;
                }
                case "detener": {   // solo la alarma que suena
                    if (!p.sonando) { r = new JSONObject().put("ok", true).put("detenida", false); break; }
                    boolean ok = p.detenerAlarma("IA (Mochi Puente)");
                    if (ok) Detener.quitar(c);
                    r = new JSONObject().put("ok", ok).put("detenida", ok);
                    break;
                }
                case "pausar": {
                    boolean pausa = a.optBoolean("pausa", true);
                    // reanudar volvería a activar reglas con zap: eso solo lo decide Nacho en la app
                    if (!pausa) for (JSONObject x : Datos.reglas(c))
                        if (x.optBoolean("activa", true) && "zap".equals(x.optString("tipo")))
                            throw new SecurityException("Hay reglas con zap activas: reanuda los avisos tú en Mochi Pavlok");
                    Datos.poner(c, "pausa", pausa);
                    if (pausa) p.limpiarPendientes();
                    r = new JSONObject().put("ok", true).put("pausa", pausa);
                    break;
                }
                default: throw new SecurityException("Acción no permitida");
            }
            out.putString("json", r.toString());
        } catch (Exception e) {
            out.putString("error", e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
        }
        return out;
    }

    private static String recortar(String s, int n) { s = s.replaceAll("[\\p{Cntrl}]", " ").trim(); return s.length() > n ? s.substring(0, n) : s; }

    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
