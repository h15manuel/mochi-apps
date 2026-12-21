// FCM (1.16): le pide a Google que despierte a Mochi TV cuando una tele tiene un aviso. Así la app no necesita una conexión
// abierta todo el día. A Google solo le llega «hay algo en Casa»: ni la tele, ni el canal, ni la foto. El aviso se recoge
// después, cifrado, por /casa/v1.
//
// La clave es la cuenta de servicio de Firebase (secreto FIREBASE_SERVICE_ACCOUNT). Nunca se escribe en el registro.
import { b64uEnc } from "./tele-auth.js";

const enc = new TextEncoder();
const ESPERA_MS = 8000;

/** json: la cuenta de servicio. Devuelve despertar(token, datos) → "ok" | "fuera" (ese token ya no existe). Lanza si hay que reintentar. */
export function crearPush(json, pedir = (...a) => fetch(...a)) {
  const c = JSON.parse(json);
  if (!/^[a-z0-9-]{4,40}$/.test(c.project_id || "") || !c.client_email || !c.private_key) throw new Error("cuenta de servicio inválida");
  let acceso = null;   // {token, vence}

  async function entrar() {
    const ahora = Math.floor(Date.now() / 1000);
    if (acceso && acceso.vence - 120 > ahora) return acceso.token;
    const der = Uint8Array.from(atob(c.private_key.replace(/-----[^-]+-----|\s/g, "")), (x) => x.charCodeAt(0));
    const llave = await crypto.subtle.importKey("pkcs8", der, { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["sign"]);
    const parte = (o) => b64uEnc(enc.encode(JSON.stringify(o)));
    const texto = parte({ alg: "RS256", typ: "JWT" }) + "." + parte({ iss: c.client_email, scope: "https://www.googleapis.com/auth/firebase.messaging",
      aud: "https://oauth2.googleapis.com/token", iat: ahora, exp: ahora + 3600 });
    const firma = b64uEnc(new Uint8Array(await crypto.subtle.sign("RSASSA-PKCS1-v1_5", llave, enc.encode(texto))));
    const r = await pedir("https://oauth2.googleapis.com/token", { method: "POST", signal: AbortSignal.timeout(ESPERA_MS),
      headers: { "content-type": "application/x-www-form-urlencoded" },
      body: new URLSearchParams({ grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer", assertion: texto + "." + firma }).toString() });
    if (!r.ok) throw new Error("google " + r.status);
    const j = await r.json();
    acceso = { token: j.access_token, vence: ahora + (j.expires_in || 3600) };
    return acceso.token;
  }

  return async function despertar(token, datos) {
    const r = await pedir(`https://fcm.googleapis.com/v1/projects/${c.project_id}/messages:send`, { method: "POST", signal: AbortSignal.timeout(ESPERA_MS),
      headers: { authorization: "Bearer " + await entrar(), "content-type": "application/json" },
      // si el celular está apagado, al prenderlo basta con el último «despierta»; la prueba va aparte para que no la reemplace
      body: JSON.stringify({ message: { token, data: datos, android: { priority: "HIGH", ttl: "86400s", collapse_key: datos.p ? "prueba" : "casa" } } }) });
    if (r.ok) return "ok";
    if (r.status === 401) acceso = null;
    const e = await r.json().catch(() => null);
    const codigo = e?.error?.details?.find((d) => d.errorCode)?.errorCode;
    if (codigo === "UNREGISTERED" || codigo === "SENDER_ID_MISMATCH") return "fuera";
    throw new Error("fcm " + r.status);
  };
}
