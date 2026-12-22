// Acceso seguro (conector 1.7): OAuth 2.1 con PKCE y registro dinámico, para que Claude, ChatGPT, Gemini u otro
// cliente MCP entren SIN clave en la dirección (la dirección es solo <worker>/mcp). Cada conexión nueva se aprueba en la
// app Mochi Puente del celular, que muestra el mismo código de 6 dígitos que la página. Cada IA tiene dos interruptores
// que maneja la app: «activo» (todo) y «teles» (control de las teles, por los dos caminos: directo y por el celular).
// Todo se revisa aquí, en Cloudflare: apagar una IA en la app corta su acceso aunque tenga un token vigente.
//
// Lo que se guarda en el Durable Object (los tokens y códigos, solo su hash SHA-256):
//   cli:<id>    cliente registrado {id, nombre, prov, uris, metodo, secreto_h, aprobado, creado, ultimo}
//   sol:<id>    solicitud de acceso esperando al celular (5 min)
//   cod:<hash>  código de autorización (2 min, un uso)
//   tok:<hash>  token de acceso (1 h)      ref:<hash>  token de renovación (60 días desde su último uso)
//   prov:<id>   interruptores de cada IA {activo, teles}
// Funciones puras sobre `store` (la API de storage del DO) para poder probarlas sin Cloudflare.

const enc = new TextEncoder();
const MIN = 60_000;
export const VIDA = { sol: 5 * MIN, cod: 2 * MIN, tok: 60 * MIN, ref: 60 * 24 * 60 * MIN };
export const NOMBRES = { claude: "Claude", chatgpt: "ChatGPT", gemini: "Gemini", otro: "Otras IA" };
const ORDEN = ["claude", "chatgpt", "gemini", "otro"];   // 1.7.2: sin el enlace antiguo (se eliminó)

export class ErrorOAuth extends Error {
  constructor(error, descripcion, { status = 400, redirigir = false } = {}) {
    super(descripcion || error);
    this.error = error; this.status = status; this.redirigir = redirigir;
  }
}

export function b64u(bytes) {
  let s = "";
  for (const b of bytes) s += String.fromCharCode(b);
  return btoa(s).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}
export const azar = (n = 32) => b64u(crypto.getRandomValues(new Uint8Array(n)));
export async function hash(s) {
  const d = new Uint8Array(await crypto.subtle.digest("SHA-256", enc.encode(String(s))));
  return [...d].map((b) => b.toString(16).padStart(2, "0")).join("");
}
export const s256 = async (v) => b64u(new Uint8Array(await crypto.subtle.digest("SHA-256", enc.encode(String(v)))));
const limpiar = (s, n) => (typeof s === "string" ? s.replace(/[\u0000-\u001f\u007f<>]/g, "").trim().slice(0, n) : "");

export function esLocal(u) {
  try { const x = new URL(u); return x.protocol === "http:" && ["localhost", "127.0.0.1", "[::1]"].includes(x.hostname); }
  catch { return false; }
}
function redirectValido(u) {
  if (typeof u !== "string" || u.length > 500) return false;
  let x;
  try { x = new URL(u); } catch { return false; }
  if (x.hash || x.username || x.password) return false;
  return x.protocol === "https:" || esLocal(u);
}
// Gemini vuelve a una dirección de Google «atada al usuario» que cambia entre intentos
// (https://oauth-redirect.googleusercontent.com/r/user_bound_custom-mcp-<id>): se acepta cualquiera de esa forma si el
// cliente se registró con una así. El código igual va solo a Google y nada sirve sin la aprobación en el celular.
const GEMINI_REDIRECT = /^https:\/\/oauth-redirect(?:-sandbox|-test)?\.googleusercontent\.com\/r\/user_bound_custom-mcp-[A-Za-z0-9_-]{1,200}$/;

/** Igual exacto; en http://localhost (apps de computador) el puerto puede cambiar (RFC 8252); Gemini, ver arriba. */
export function mismoRedirect(registrado, pedido) {
  if (typeof pedido !== "string") return false;
  if (registrado === pedido) return true;
  if (GEMINI_REDIRECT.test(registrado) && GEMINI_REDIRECT.test(pedido)) return true;
  if (!esLocal(registrado) || !esLocal(pedido)) return false;
  const a = new URL(registrado), b = new URL(pedido);
  return a.hostname === b.hostname && a.pathname === b.pathname && a.search === b.search;
}
/** Qué IA es, por la dirección a la que vuelve (no por el nombre que dice ser, que cualquiera puede inventar). */
// 1.8.2 (revisión de seguridad): hosts EXACTOS y TODAS las direcciones del mismo proveedor. Antes bastaba que una calzara:
// un extraño registraba [claude.ai…, atacante…] y el celular mostraba «Claude quiere conectarse».
const HOSTS = {
  claude: ["claude.ai", "claude.com"],
  chatgpt: ["chatgpt.com", "chat.openai.com"],
  gemini: ["oauth-redirect.googleusercontent.com", "oauth-redirect-sandbox.googleusercontent.com", "oauth-redirect-test.googleusercontent.com", "gemini.google.com"],
};
function provDeUri(u) {
  let h;
  try { h = new URL(u).hostname.toLowerCase(); } catch { return null; }
  for (const [p, l] of Object.entries(HOSTS)) if (l.includes(h)) return p;
  return null;
}
export function proveedorDe(uris, nombre) {
  const provs = new Set(uris.map(provDeUri));
  if (provs.size === 1 && !provs.has(null)) return [...provs][0];
  if (uris.some((u) => provDeUri(u))) return "otro";   // mezcla de un proveedor con otra cosa: nunca se presenta como ese proveedor
  // apps de computador (vuelven a localhost): solo queda el nombre; igual hay que aprobarlas en el celular
  if (uris.length && uris.every(esLocal)) {
    const n = String(nombre || "").toLowerCase();
    if (n.includes("claude")) return "claude";
    if (n.includes("gemini")) return "gemini";
    if (/chatgpt|openai|codex/.test(n)) return "chatgpt";
  }
  return "otro";
}
export const hostDe = (uris) => [...new Set(uris.map((u) => { try { return new URL(u).host; } catch { return ""; } }).filter(Boolean))].join(", ").slice(0, 80);

function permisos(prov, v) {
  return { activo: !!(v && v.activo), teles: !v || v.teles !== false };
}
export async function permisosDe(store, prov) { return permisos(prov, await store.get("prov:" + prov)); }

// ---------- 1.8.2: ventana para conectar IA ----------
// Solo se registran o conectan IA nuevas durante 10 min después de tocar «Conectar una IA» en Mochi Puente (el celular la
// abre por su WebSocket autenticado). Fuera de la ventana el conector rechaza /register y /authorize: así nadie que solo
// conozca la dirección puede mandarte solicitudes falsas ni llenar la cola de solicitudes.
export const VENTANA_MS = 10 * MIN;
export async function ventanaAbierta(store, ahora = Date.now()) { return ((await store.get("ventana")) || 0) > ahora; }
export async function abrirVentana(store, minutos = 10, ahora = Date.now()) {
  const m = Math.max(0, Math.min(30, Number(minutos) || 0));
  await store.put("ventana", m > 0 ? ahora + m * MIN : 0);
  return m > 0;
}
const CERRADA = "Para conectar una IA nueva, abre Mochi Puente en tu celular y toca «Conectar una IA»; después vuelve a intentarlo aquí.";

// ---------- registro dinámico (RFC 7591) ----------
export async function registrar(store, body, ahora = Date.now()) {
  if (!(await ventanaAbierta(store, ahora))) throw new ErrorOAuth("access_denied", CERRADA, { status: 403 });
  const uris = body && body.redirect_uris;
  if (!Array.isArray(uris) || !uris.length || uris.length > 10 || !uris.every(redirectValido))
    throw new ErrorOAuth("invalid_redirect_uri", "Las direcciones de vuelta tienen que ser https (o http://localhost).");
  const nombre = limpiar(body.client_name, 60) || "Sin nombre";
  const metodo = ["client_secret_post", "client_secret_basic"].includes(body.token_endpoint_auth_method) ? body.token_endpoint_auth_method : "none";
  // tope: como mucho 20 clientes sin aprobar (registrarse es libre; usar el conector no)
  const sinAprobar = [...(await store.list({ prefix: "cli:" })).values()].filter((c) => !c.aprobado).sort((a, b) => a.creado - b.creado);
  if (sinAprobar.length >= 20) await store.delete(sinAprobar.slice(0, sinAprobar.length - 19).map((c) => "cli:" + c.id));
  const id = "mp-" + azar(16);
  const secreto = metodo === "none" ? null : azar(32);
  await store.put("cli:" + id, { id, nombre, prov: proveedorDe(uris, nombre), uris, metodo,
    secreto_h: secreto ? await hash(secreto) : null, aprobado: false, creado: ahora, ultimo: 0 });
  return { client_id: id, ...(secreto ? { client_secret: secreto, client_secret_expires_at: 0 } : {}),
    client_id_issued_at: Math.floor(ahora / 1000), client_name: nombre, redirect_uris: uris,
    grant_types: ["authorization_code", "refresh_token"], response_types: ["code"], token_endpoint_auth_method: metodo };
}

// ---------- autorización: la página espera a que Nacho apruebe en el celular ----------
export async function nuevaSolicitud(store, p, ahora = Date.now()) {
  if (!(await ventanaAbierta(store, ahora))) throw new ErrorOAuth("access_denied", CERRADA, { status: 403 });
  const cli = typeof p.client_id === "string" && p.client_id.length < 100 && await store.get("cli:" + p.client_id);
  if (!cli) throw new ErrorOAuth("invalid_client", "Esta IA no está registrada. Borra el conector en la IA y agrégalo de nuevo.");
  if (!cli.uris.some((u) => mismoRedirect(u, p.redirect_uri)))
    throw new ErrorOAuth("invalid_request", "La dirección de vuelta no corresponde a esta IA.");
  // de aquí en adelante los errores vuelven a la IA (la dirección ya es de confianza)
  if (p.response_type !== "code") throw new ErrorOAuth("unsupported_response_type", "Solo response_type=code", { redirigir: true });
  if (p.code_challenge_method !== "S256" || !/^[A-Za-z0-9_-]{43,128}$/.test(p.code_challenge || ""))
    throw new ErrorOAuth("invalid_request", "Falta PKCE (S256)", { redirigir: true });
  if (p.state != null && String(p.state).length > 1000) throw new ErrorOAuth("invalid_request", "state muy largo", { redirigir: true });
  const sols = [...(await store.list({ prefix: "sol:" })).values()];
  const vencidas = sols.filter((s) => s.vence < ahora).map((s) => "sol:" + s.id);
  if (vencidas.length) await store.delete(vencidas);
  if (sols.length - vencidas.length >= 5)
    throw new ErrorOAuth("temporarily_unavailable", "Hay muchas solicitudes esperando. Espera unos minutos.", { status: 429 });
  const id = azar(24);
  const codigo = String(crypto.getRandomValues(new Uint32Array(1))[0] % 1_000_000).padStart(6, "0");
  const sol = { id, codigo, cid: cli.id, prov: cli.prov, cliente: cli.nombre, host: hostDe([p.redirect_uri]), local: esLocal(p.redirect_uri),
    redirect_uri: p.redirect_uri, challenge: p.code_challenge, state: p.state ?? null, navegador: p.navegador,
    estado: "esperando", vence: ahora + VIDA.sol };
  await store.put("sol:" + id, sol);
  return sol;
}

/** Lo que pregunta la página cada 2 s. Solo responde al mismo navegador (cookie) que abrió la solicitud. */
export async function estadoSolicitud(store, id, navegador, ahora = Date.now()) {
  const sol = typeof id === "string" && id && await store.get("sol:" + id);
  if (!sol || !navegador || sol.navegador !== navegador) return { estado: "vencida" };
  if (sol.vence < ahora) { await store.delete("sol:" + id); return { estado: "vencida" }; }
  if (sol.estado === "esperando") return { estado: "esperando" };
  await store.delete("sol:" + id);   // la dirección con el código se entrega una sola vez
  return { estado: sol.estado, ir: sol.ir };
}

/** Lo decide Nacho en la app del celular. Aprobar enciende esa IA. */
export async function decidir(store, id, ok, ahora = Date.now()) {
  const sol = typeof id === "string" && id && await store.get("sol:" + id);
  if (!sol || sol.estado !== "esperando" || sol.vence < ahora) return false;
  const u = new URL(sol.redirect_uri);
  if (ok) {
    const code = azar(32);
    const cli = await store.get("cli:" + sol.cid);
    if (!cli) return false;
    const prev = await store.get("prov:" + cli.prov);
    await store.put({
      ["cod:" + await hash(code)]: { cid: sol.cid, redirect_uri: sol.redirect_uri, challenge: sol.challenge, vence: ahora + VIDA.cod },
      ["cli:" + cli.id]: { ...cli, aprobado: true },
      ["prov:" + cli.prov]: { ...permisos(cli.prov, prev), activo: true },
      ventana: 0,   // 1.8.2: aprobada una, la ventana se cierra (no queda abierta de más)
    });
    u.searchParams.set("code", code);
  } else {
    u.searchParams.set("error", "access_denied");
    u.searchParams.set("error_description", "Nacho rechazó la conexión en Mochi Puente");
  }
  if (sol.state != null) u.searchParams.set("state", sol.state);
  await store.put("sol:" + id, { ...sol, estado: ok ? "aprobada" : "rechazada", ir: u.toString(), vence: ahora + VIDA.cod });
  return true;
}

// ---------- tokens ----------
// renov: al renovar se devuelve el MISMO token de renovación con el plazo extendido (Gemini lo exige: «avoid rotating
// the Refresh Token»; Claude y ChatGPT aceptan las dos formas). Solo el código de autorización crea uno nuevo.
async function emitir(store, cli, ahora, renov = null) {
  const acceso = "mpa_" + azar(32);
  renov = renov || "mpr_" + azar(32);
  await store.put({ ["tok:" + await hash(acceso)]: { cid: cli.id, vence: ahora + VIDA.tok },
    ["ref:" + await hash(renov)]: { cid: cli.id, vence: ahora + VIDA.ref } });
  return { access_token: acceso, token_type: "Bearer", expires_in: VIDA.tok / 1000, refresh_token: renov, scope: "mochi" };
}

export async function token(store, f, ahora = Date.now()) {
  const cli = typeof f.client_id === "string" && f.client_id.length < 100 && await store.get("cli:" + f.client_id);
  if (!cli || !cli.aprobado) throw new ErrorOAuth("invalid_client", "Cliente desconocido", { status: 401 });
  if (cli.secreto_h && (!f.client_secret || (await hash(f.client_secret)) !== cli.secreto_h))
    throw new ErrorOAuth("invalid_client", "Clave del cliente incorrecta", { status: 401 });
  if (f.grant_type === "authorization_code") {
    const k = "cod:" + await hash(f.code || "");
    const c = await store.get(k);
    if (c) await store.delete(k);   // un solo uso, aunque falle lo demás
    if (!c || c.vence < ahora || c.cid !== cli.id) throw new ErrorOAuth("invalid_grant", "Código inválido o vencido");
    if (f.redirect_uri && f.redirect_uri !== c.redirect_uri) throw new ErrorOAuth("invalid_grant", "redirect_uri distinta");
    if (!f.code_verifier || (await s256(f.code_verifier)) !== c.challenge) throw new ErrorOAuth("invalid_grant", "PKCE no calza");
    await limpiarVencidos(store, ahora);
    return emitir(store, cli, ahora);
  }
  if (f.grant_type === "refresh_token") {
    const k = "ref:" + await hash(f.refresh_token || "");
    const r = await store.get(k);
    if (!r || r.vence < ahora || r.cid !== cli.id) throw new ErrorOAuth("invalid_grant", "Renovación inválida o vencida");
    return emitir(store, cli, ahora, f.refresh_token);   // el mismo, con 60 días más desde hoy
  }
  throw new ErrorOAuth("unsupported_grant_type", "Solo authorization_code y refresh_token");
}

/** Quién llama con este token y qué puede hacer (o null). */
export async function revisarToken(store, t, ahora = Date.now()) {
  if (typeof t !== "string" || !t.startsWith("mpa_") || t.length > 100) return null;
  const tok = await store.get("tok:" + await hash(t));
  if (!tok || tok.vence < ahora) return null;
  const cli = await store.get("cli:" + tok.cid);
  if (!cli) return null;
  if (ahora - (cli.ultimo || 0) > 10 * MIN) await store.put("cli:" + cli.id, { ...cli, ultimo: ahora });
  return { prov: cli.prov, nombre: NOMBRES[cli.prov], ...(await permisosDe(store, cli.prov)) };
}

export async function limpiarVencidos(store, ahora = Date.now()) {
  const borrar = [];
  for (const p of ["tok:", "ref:", "cod:", "sol:"]) for (const [k, v] of await store.list({ prefix: p })) if (!v || v.vence < ahora) borrar.push(k);
  for (const [k, c] of await store.list({ prefix: "cli:" })) if (!c.aprobado && ahora - c.creado > 24 * 60 * MIN) borrar.push(k);
  for (let i = 0; i < borrar.length; i += 128) await store.delete(borrar.slice(i, i + 128));
}

// ---------- lo que ve y maneja la app del celular ----------
export async function estadoIas(store, ahora = Date.now()) {
  const clis = [...(await store.list({ prefix: "cli:" })).values()].filter((c) => c.aprobado);
  const provs = await store.list({ prefix: "prov:" });
  const proveedores = ORDEN.filter((p) => p !== "otro" || clis.some((c) => c.prov === "otro")).map((p) => ({
    id: p, nombre: NOMBRES[p], ...permisos(p, provs.get("prov:" + p)),
    conexiones: clis.filter((c) => c.prov === p).map((c) => ({ id: c.id, nombre: c.nombre, host: hostDe(c.uris), creado: c.creado, ultimo: c.ultimo })),
  }));
  const pendientes = [...(await store.list({ prefix: "sol:" })).values()].filter((s) => s.estado === "esperando" && s.vence >= ahora)
    .map((s) => ({ id: s.id, codigo: s.codigo, prov: s.prov, ia: NOMBRES[s.prov], cliente: s.cliente, host: s.host, local: s.local, vence: s.vence }));
  const ventana = (await store.get("ventana")) || 0;
  return { t: "ias", ahora, proveedores, pendientes, ventana: ventana > ahora ? ventana : 0 };
}

/** accion: activar | apagar | teles_si | teles_no | quitar (borra sus conexiones: tendrá que conectarse y aprobarse de nuevo). */
export async function accionIa(store, accion, id) {
  if (typeof id !== "string" || !Object.hasOwn(NOMBRES, id)) return false;
  const p = await permisosDe(store, id);
  if (accion === "activar" || accion === "apagar") await store.put("prov:" + id, { ...p, activo: accion === "activar" });
  else if (accion === "teles_si" || accion === "teles_no") await store.put("prov:" + id, { ...p, teles: accion === "teles_si" });
  else if (accion === "quitar") {
    const ids = new Set([...(await store.list({ prefix: "cli:" })).values()].filter((c) => c.prov === id).map((c) => c.id));
    const borrar = [...ids].map((c) => "cli:" + c);
    for (const pre of ["tok:", "ref:", "cod:"]) for (const [k, v] of await store.list({ prefix: pre })) if (v && ids.has(v.cid)) borrar.push(k);
    for (let i = 0; i < borrar.length; i += 128) await store.delete(borrar.slice(i, i + 128));
    await store.put("prov:" + id, { ...p, activo: false });
  } else return false;
  return true;
}
