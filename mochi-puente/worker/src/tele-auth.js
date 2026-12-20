// Puente directo (docs/PUENTE-DIRECTO.md): revisión de una tele ANTES de tocar el Durable Object.
// Sin estado: el nonce va firmado con HMAC (NONCE_KEY) y vale 30 s. El «un solo uso» del nonce y el
// «n que solo sube» los revisa después el DO (es el único con memoria).
// Todo en WebCrypto puro, sin nada de Cloudflare, para poder probarlo con node --test.

export const RUTA = "/tele/v1";
export const ETIQUETA = "mochi-puente-tele-v1";
const NONCE_SEG = 30;
const MAX_DURACION_SEG = 72 * 3600;   // un boleto nunca vale más de 3 días (Mamá los firma por 48 h)
const ID_RE = /^[a-z0-9-]{1,32}$/;
const PKG_RE = /^[A-Za-z0-9_.]{3,60}$/;
const MAX_APPS = 20;   // con el nombre y lo demás debe caber en los 2 KB del attachment del DO
const enc = new TextEncoder();

export function b64uDec(s) {
  if (typeof s !== "string" || !/^[A-Za-z0-9_\-+/]*={0,2}$/.test(s)) throw new Error("base64");
  s = s.replace(/-/g, "+").replace(/_/g, "/");
  while (s.length % 4) s += "=";
  return Uint8Array.from(atob(s), (c) => c.charCodeAt(0));
}
export function b64uEnc(u8) {
  let s = "";
  for (const b of u8) s += String.fromCharCode(b);
  return btoa(s).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

async function hmacKey(secreto) {
  return crypto.subtle.importKey("raw", enc.encode(secreto), { name: "HMAC", hash: "SHA-256" }, false, ["sign", "verify"]);
}

/** Nonce nuevo: <azar>.<segundos>.<hmac>. */
export async function nuevoNonce(secreto, ahoraSeg = Math.floor(Date.now() / 1000)) {
  const azar = b64uEnc(crypto.getRandomValues(new Uint8Array(24)));
  const cuerpo = azar + "." + ahoraSeg;
  const mac = new Uint8Array(await crypto.subtle.sign("HMAC", await hmacKey(secreto), enc.encode(cuerpo)));
  return cuerpo + "." + b64uEnc(mac);
}

/** ¿Es un nonce nuestro y reciente? Devuelve su hora o null. */
export async function nonceValido(secreto, nonce, ahoraSeg = Math.floor(Date.now() / 1000)) {
  if (typeof nonce !== "string" || nonce.length > 120) return null;
  const p = nonce.split(".");
  if (p.length !== 3 || !/^\d{1,12}$/.test(p[1])) return null;
  const t = Number(p[1]);
  if (Math.abs(ahoraSeg - t) > NONCE_SEG) return null;
  let mac;
  try { mac = b64uDec(p[2]); } catch { return null; }
  const ok = await crypto.subtle.verify("HMAC", await hmacKey(secreto), mac, enc.encode(p[0] + "." + p[1]));
  return ok ? t : null;
}

const llaves = new Map();   // SPKI base64 → CryptoKey (la de Mamá se reusa entre pedidos)
export async function llavePublica(spkiB64) {
  if (llaves.has(spkiB64)) return llaves.get(spkiB64);
  const k = await crypto.subtle.importKey("spki", b64uDec(spkiB64), { name: "ECDSA", namedCurve: "P-256" }, false, ["verify"]);
  if (llaves.size > 64) llaves.clear();
  llaves.set(spkiB64, k);
  return k;
}

/** Firma ECDSA P-256/SHA-256 en formato P1363 (r‖s, 64 bytes), como la manda la Hija ya convertida. */
export async function firmaValida(llave, firmaB64, texto) {
  let f;
  try { f = b64uDec(firmaB64); } catch { return false; }
  if (f.length !== 64) return false;
  try { return await crypto.subtle.verify({ name: "ECDSA", hash: "SHA-256" }, llave, f, enc.encode(texto)); }
  catch { return false; }
}

function limpiarNombre(s) {
  return String(s || "").replace(/[\u0000-\u001f\u007f<>"`]/g, "").trim().slice(0, 40);
}

/**
 * Revisa los encabezados de una tele. Devuelve {ok:true, tele:{...}} o {ok:false, motivo} (el motivo es
 * solo para el registro interno: a la tele se le responde 401 sin detalle).
 */
export async function revisarTele(headers, { mamaPub, nonceKey, host, nMin = 0, ahoraSeg = Math.floor(Date.now() / 1000) }) {
  const mal = (motivo) => ({ ok: false, motivo });
  if (!mamaPub || !nonceKey) return mal("sin configurar");
  const boleto64 = headers.get("x-mochi-boleto") || "";
  const firmaMama = headers.get("x-mochi-firma-mama") || "";
  const nonce = headers.get("x-mochi-nonce") || "";
  const firmaTele = headers.get("x-mochi-firma-tele") || "";
  if (!boleto64 || boleto64.length > 4096 || !firmaMama || !nonce || !firmaTele) return mal("faltan datos");

  const tNonce = await nonceValido(nonceKey, nonce, ahoraSeg);
  if (tNonce === null) return mal("nonce");

  // 1) la firma de Mamá, sobre el texto base64 exacto del boleto
  let mama;
  try { mama = await llavePublica(mamaPub); } catch { return mal("MAMA_PUB inválida"); }
  if (!(await firmaValida(mama, firmaMama, boleto64))) return mal("firma de Mamá");

  // 2) el boleto
  let b;
  try { b = JSON.parse(new TextDecoder("utf-8", { fatal: true }).decode(b64uDec(boleto64))); } catch { return mal("boleto ilegible"); }
  if (!b || typeof b !== "object" || b.v !== 1) return mal("versión");
  if (!Number.isSafeInteger(b.n) || b.n < 0 || b.n < nMin) return mal("n");
  if (typeof b.tele !== "string" || !ID_RE.test(b.tele)) return mal("id");
  if (typeof b.pub !== "string" || b.pub.length > 200) return mal("pub");
  if (b.host !== host) return mal("host");
  if (!Number.isSafeInteger(b.desde) || !Number.isSafeInteger(b.hasta)) return mal("fechas");
  if (b.hasta <= b.desde || b.hasta - b.desde > MAX_DURACION_SEG) return mal("duración");
  if (ahoraSeg < b.desde - 300 || ahoraSeg >= b.hasta) return mal("vencido");
  const apps = Array.isArray(b.apps_ok) ? b.apps_ok : [];
  if (apps.length > MAX_APPS || !apps.every((p) => typeof p === "string" && PKG_RE.test(p))) return mal("apps_ok");

  // 3) la firma de la tele (prueba que tiene la llave privada del boleto)
  let llaveTele;
  try { llaveTele = await llavePublica(b.pub); } catch { return mal("pub inválida"); }
  if (!(await firmaValida(llaveTele, firmaTele, nonce + "|" + b.tele + "|" + host + "|" + ETIQUETA))) return mal("firma de la tele");

  return { ok: true, tele: {
    id: b.tele, nombre: limpiarNombre(b.nombre) || b.tele, n: b.n, hasta: b.hasta,
    defecto: b.defecto === true, apps_ok: apps, nonce,
  } };
}
