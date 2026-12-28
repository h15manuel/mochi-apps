// Mochi Puente — conector MCP para Claude.
// Cada IA (Claude, ChatGPT…) habla con /mcp con OAuth y se aprueba en el celular (acceso.js); la app Mochi Puente del
// celular se conecta a /telefono por WebSocket (con PHONE_KEY) y hace lo que pide cada módulo. Las claves no viven en el
// repo: PHONE_KEY es un secreto del Worker (lo carga el workflow desde los secretos de GitHub). 1.7.2: ya no existe la
// dirección larga /mcp/<clave>: cualquier /mcp/<algo> responde 404.
//
// Módulos: cada app que maneja el puente es un archivo en src/modulos/ con sus herramientas.
// El celular solo sabe hacer cosas genéricas (firmar y reenviar «http», leer «sql», «abrir» enlaces),
// así que si una app cambia por dentro se arregla su módulo aquí y no hay que reinstalar nada.
import { DurableObject } from "cloudflare:workers";
import * as mochy from "./modulos/mochy.js";
import * as youtube from "./modulos/youtube.js";
import * as puente from "./modulos/puente.js";
import * as tele from "./modulos/tele.js";
import * as tmplayer from "./modulos/tmplayer.js";
import * as parlante from "./modulos/parlante.js";
import * as pavlok from "./modulos/pavlok.js";
import * as player from "./modulos/player.js";
import { RUTA as RUTA_TELE, nuevoNonce, revisarTele, b64uEnc, b64uDec } from "./tele-auth.js";
import * as casa from "./casa.js";
import { crearPush } from "./fcm.js";
import * as acceso from "./acceso.js";
import { metadatosRecurso, metadatosServidor, paginaAutorizar, paginaError, CORS } from "./paginas.js";

const MODULOS = [puente, mochy, youtube, tele, tmplayer, parlante, pavlok, player];
const VERSION = "1.16.0";
const PROTOCOLOS = ["2025-11-25", "2025-06-18", "2025-03-26", "2024-11-05"];
const ESPERA_MS = 25_000;
const MAX_MSG = 2 * 1024 * 1024;   // tope por mensaje de una tele o del celular

const HERRAMIENTAS = MODULOS.flatMap((m) => m.herramientas);
const DUENO = new Map(MODULOS.flatMap((m) => m.herramientas.map((h) => [h.name, m])));
// Instrucciones del servidor: cualquier cliente MCP (Claude, ChatGPT u otro) las recibe en «initialize» y con eso sabe
// usar las herramientas sin que Nacho le explique nada. Cada módulo aporta las suyas.
const INSTRUCCIONES = "Conector de Mochi Puente: maneja por comandos las apps de Nacho, en su celular (Mochy Music, Mochi Tube, Mochi Play) " +
  "y en sus teles (Mochi TV y Mochi Hija; ahí también está Mochi Play). Cada acción es una herramienta con argumentos validados; no existen órdenes libres. " +
  // 1.7.1: regla de dispositivo. Nacho casi nunca dice dónde: la IA lo deduce de lo que pide (pedido de Nacho, 21/12/2026)
  "DÓNDE (Nacho casi nunca lo dice; dedúcelo sin preguntar): " +
  "1) Si nombra el lugar ('en la tele', 'en la sala', 'en el celular', 'en el parlante' o el nombre de una tele), eso manda siempre. " +
  "2) Música (canciones, artistas, playlists, 'ponme algo', 'pon música'): SIEMPRE el celular (Mochy Music), aunque la tele esté en uso; no toques la tele. " +
  "3) Ver algo (series, anime, películas, capítulos, Twitch, Kick, Pluto, 'lo último que vi', 'sigue con X'): la tele por defecto. " +
  "4) Videos de YouTube (no música): si la tele por defecto está en uso (estado_tele dice que suena algo o hay una app abierta que no es el inicio), en la tele con youtube_tele; si no, en el celular (buscar_videos y abrir_video). " +
  "5) Controles sin lugar (pausa, sigue, siguiente, volumen, 'súbele'): donde esté sonando algo (que_suena en el celular, estado_tele en la tele, que_suena_parlante en el parlante); si suenan los dos, donde fue tu última acción. " +
  "6) '¿Qué suena?' mira primero el celular; '¿qué estoy viendo?' mira la tele. " +
  "7) Lo que no tiene que ver con sus apps (clima, noticias, dudas) no usa este conector. " +
  "Cuando dedujiste el lugar, dilo en la respuesta en pocas palabras ('Listo, en el celular') para que Nacho pueda corregirte. " +
  MODULOS.map((m) => m.instrucciones).join(" ") + " Responde en español de Chile, con tú, corto.";

function igual(a, b) {
  const x = new TextEncoder().encode(a || ""), y = new TextEncoder().encode(b || "");
  if (x.length !== y.length || x.length === 0) return false;
  let d = 0;
  for (let i = 0; i < x.length; i++) d |= x[i] ^ y[i];
  return d === 0;
}
// Mochi Hija y las versiones viejas todavía dicen «Mochi Player»: la app se llama Mochi Play
const nombreDeHoy = (s) => String(s).replace(/Mochi Player/g, "Mochi Play");
const json = (o, status = 200, extra = {}) => new Response(JSON.stringify(o), { status, headers: { "content-type": "application/json", ...extra } });
const dob = (env) => env.TELEFONO.get(env.TELEFONO.idFromName("nacho"));

// 1.7: lo que la IA no tiene permitido se corta aquí, antes de llegar al celular o a la tele (los dos caminos)
function sinTeles(quien) {
  return new Error(`Nacho apagó el control de las teles para ${quien.nombre} (en la app Mochi Puente). Pídele que lo encienda si lo necesitas.`);
}

async function usarHerramienta(env, nombre, args, ec, quien) {
  const modulo = DUENO.get(nombre);
  if (!modulo) throw new Error("Herramienta desconocida: " + nombre);
  const tel = dob(env);
  const teles = !!(quien && quien.teles);
  if (modulo === tele && !teles) throw sinTeles(quien);   // y además cada camino a la tele lo vuelve a revisar (ctx)
  // 1.6: tiempos de cada tramo de las órdenes a las teles (herramienta tiempos_tele), para saber dónde se va el tiempo
  const tramos = [];
  const medir = async (camino, cmd, fn) => {
    const t0 = Date.now();
    let r, ok = false;
    try { r = await fn(); ok = r.ok; return r; }
    finally {
      const d = (r && r.data) || {};
      tramos.push({ camino, cmd: String(cmd || "").slice(0, 20), ms: Date.now() - t0, ok,
        ...(Number.isFinite(d._ms_mama) ? { ms_mama: d._ms_mama } : {}), ...(Number.isFinite(d._ms) ? { ms_tele: d._ms } : {}),
        ...(typeof d.route === "string" ? { ruta: d.route.slice(0, 12) } : {}) });
    }
  };
  const ctx = {
    pedir: async (op, a = {}) => {
      if ((op === "tele" || op === "teles") && !teles) throw sinTeles(quien);
      // Mochi Tube tiene su propia conexión con las teles: el mismo interruptor vale ahí (y la app lo vuelve a revisar)
      if (op === "app" && a.app === "tube" && !teles) {
        if (a.metodo === "tele") throw sinTeles(quien);
        a = { ...a, args: { ...(a.args || {}), sinTele: true } };
      }
      const r = op === "tele" ? await medir("celular", a.cmd, () => tel.ejecutar(op, a)) : await tel.ejecutar(op, a);
      if (!r.ok) throw new Error(r.error || "Mochi Puente no respondió");
      return r.data || {};
    },
    // puente directo: las teles conectadas solas a Cloudflare
    telesDirecto: async () => { if (!teles) throw sinTeles(quien); return tel.telesDirecto(); },
    pedirTele: async (id, cmd, a = {}) => {
      if (!teles) throw sinTeles(quien);
      const r = await medir("directo", cmd, () => tel.ejecutarTele(id, cmd, a));
      if (!r.ok) throw new Error(r.error || "La tele no respondió");
      return r.data || {};
    },
    recordar: (canciones) => tel.recordar(canciones),
    resolver: (ids) => tel.resolver(ids),
    tiempos: () => tel.tiempos(),
  };
  const t0 = Date.now();
  try { return await modulo.usar(nombre, args, ctx); }
  finally {
    // sin esperar: anotar no debe demorar la respuesta (waitUntil deja terminar la escritura después de responder)
    if (tramos.length) {
      const p = tel.anotarTiempo({ at: t0, herramienta: nombre, ms: Date.now() - t0, tramos: tramos.slice(0, 12) }).catch(() => {});
      if (ec && typeof ec.waitUntil === "function") ec.waitUntil(p);
    }
  }
}

// ---------- MCP (HTTP con JSON, sin SSE) ----------
async function mcp(request, env, ec, quien) {
  if (request.method === "GET") return new Response("Usa POST", { status: 405, headers: { allow: "POST" } });
  if (request.method === "DELETE") return new Response(null, { status: 204 });
  if (request.method !== "POST") return new Response(null, { status: 405 });
  let msg;
  try { msg = await request.json(); } catch { return json({ jsonrpc: "2.0", id: null, error: { code: -32700, message: "JSON inválido" } }, 400); }
  const lote = Array.isArray(msg) ? msg : [msg];
  const respuestas = [];
  for (const m of lote) if (m && m.id !== undefined && m.id !== null) respuestas.push(await responder(m, env, ec, quien));
  if (!respuestas.length) return new Response(null, { status: 202 });
  return json(Array.isArray(msg) ? respuestas : respuestas[0]);
}

async function responder(m, env, ec, quien) {
  const ok = (result) => ({ jsonrpc: "2.0", id: m.id, result });
  switch (m.method) {
    case "initialize": {
      const pedido = m.params && m.params.protocolVersion;
      return ok({ protocolVersion: PROTOCOLOS.includes(pedido) ? pedido : PROTOCOLOS[1],
        capabilities: { tools: { listChanged: false } },
        serverInfo: { name: "mochi-puente", title: "Mochi Puente", version: VERSION }, instructions: INSTRUCCIONES });
    }
    case "ping": return ok({});
    case "tools/list": return ok({ tools: HERRAMIENTAS });
    case "resources/list": return ok({ resources: [] });
    case "prompts/list": return ok({ prompts: [] });
    case "tools/call": {
      if (!quien.activo) return ok({ content: [{ type: "text", text: `No se pudo: Nacho apagó el acceso de ${quien.nombre} a Mochi Puente (en la app del celular). Pídele que lo encienda.` }], isError: true });
      try {
        const r = await usarHerramienta(env, m.params && m.params.name, (m.params && m.params.arguments) || {}, ec, quien);
        if (r && typeof r === "object" && r.imagen)   // captura de la tele
          return ok({ content: [{ type: "image", data: r.imagen, mimeType: "image/jpeg" }, { type: "text", text: String(r.texto || "") }] });
        return ok({ content: [{ type: "text", text: nombreDeHoy(r ?? "Listo.") }] });
      } catch (e) {
        return ok({ content: [{ type: "text", text: "No se pudo: " + nombreDeHoy(e && e.message ? e.message : e) }], isError: true });
      }
    }
  }
  return { jsonrpc: "2.0", id: m.id, error: { code: -32601, message: "Método no soportado: " + m.method } };
}

// ---------- entrada ----------
export default {
  async fetch(request, env, ec) {
    const url = new URL(request.url);
    const partes = url.pathname.split("/").filter(Boolean);
    // 1.7: dirección corta <worker>/mcp con OAuth (cada IA se aprueba en el celular)
    if (url.pathname === "/mcp") {
      const m = (request.headers.get("authorization") || "").match(/^Bearer\s+(\S+)$/i);
      const quien = m ? await dob(env).revisarToken(m[1]) : null;
      if (!quien) return json({ error: "invalid_token", error_description: "Falta iniciar sesión (OAuth)" }, 401,
        { "www-authenticate": `Bearer resource_metadata="${url.origin}/.well-known/oauth-protected-resource"` });
      return mcp(request, env, ec, quien);
    }
    const oauth = await rutasOAuth(request, env, url);
    if (oauth) return oauth;
    if (partes[0] === "telefono" && partes.length === 1) {
      const auth = request.headers.get("authorization") || "";
      if (!igual(auth.replace(/^Bearer\s+/i, ""), env.PHONE_KEY)) return new Response("No", { status: 401 });
      if ((request.headers.get("upgrade") || "").toLowerCase() !== "websocket") return new Response("Falta WebSocket", { status: 426 });
      // pedido nuevo con solo lo necesario: el DO confía en x-mochi-rol porque únicamente lo arma este Worker
      return env.TELEFONO.get(env.TELEFONO.idFromName("nacho")).fetch(new Request("https://do/telefono", {
        headers: { upgrade: "websocket", "x-mochi-rol": "telefono" } }));
    }
    if (url.pathname === RUTA_TELE + "/nonce") return nonceTele(request, env);
    if (url.pathname === RUTA_TELE) return entradaTele(request, env, url);
    if (url.pathname === casa.RUTA + "/nonce") return nonceTele(request, env);
    if (url.pathname === casa.RUTA) return entradaCasa(request, env, url);
    if (url.pathname === "/") return new Response("Mochi Puente " + VERSION, { headers: { "content-type": "text/plain; charset=utf-8" } });
    return new Response("No", { status: 404 });
  },
};

// ---------- 1.7: OAuth 2.1 (los datos y reglas viven en acceso.js; las páginas en paginas.js) ----------
const errorOAuth = (r, extra = {}) => json({ error: r.error, error_description: r.error_description }, r.status || 400, { "cache-control": "no-store", ...extra });

async function rutasOAuth(request, env, url) {
  const ruta = url.pathname;
  const publica = ruta.startsWith("/.well-known/") || ruta === "/register" || ruta === "/token";
  if (publica && request.method === "OPTIONS") return new Response(null, { status: 204, headers: CORS });
  if (ruta === "/.well-known/oauth-protected-resource" || ruta === "/.well-known/oauth-protected-resource/mcp")
    return json(metadatosRecurso(url.origin), 200, CORS);
  if (ruta === "/.well-known/oauth-authorization-server" || ruta === "/.well-known/oauth-authorization-server/mcp")
    return json(metadatosServidor(url.origin), 200, CORS);

  if (ruta === "/register") {
    if (request.method !== "POST") return new Response(null, { status: 405, headers: { allow: "POST", ...CORS } });
    if (!(await limite(env, request))) return errorOAuth({ error: "slow_down", error_description: "Calma", status: 429 }, CORS);
    let body;
    try { body = await request.json(); } catch { return errorOAuth({ error: "invalid_client_metadata", error_description: "JSON inválido" }, CORS); }
    const r = await dob(env).registrar(body);
    return r.error ? errorOAuth(r, CORS) : json(r, 201, { "cache-control": "no-store", ...CORS });
  }

  if (ruta === "/authorize") {
    if (request.method !== "GET") return new Response(null, { status: 405, headers: { allow: "GET" } });
    if (!(await limite(env, request))) return paginaError("Demasiados intentos. Espera un minuto.", 429);
    const q = url.searchParams;
    const nav = acceso.azar(24);
    const r = await dob(env).nuevaSolicitud({ client_id: q.get("client_id"), redirect_uri: q.get("redirect_uri"),
      response_type: q.get("response_type"), code_challenge: q.get("code_challenge"), code_challenge_method: q.get("code_challenge_method"),
      state: q.get("state"), navegador: await acceso.hash(nav) });
    if (r.error && r.redirigir) {
      const u = new URL(q.get("redirect_uri"));
      u.searchParams.set("error", r.error);
      if (q.get("state") != null) u.searchParams.set("state", q.get("state"));
      return Response.redirect(u.toString(), 302);
    }
    if (r.error) return paginaError(r.error_description, r.status || 400);
    return paginaAutorizar(r, nav);
  }

  if (ruta === "/autorizar/estado") {
    const cookie = (request.headers.get("cookie") || "").match(/(?:^|;\s*)mp_nav=([A-Za-z0-9_-]+)/);
    const r = cookie ? await dob(env).estadoSolicitud(url.searchParams.get("s"), await acceso.hash(cookie[1])) : { estado: "vencida" };
    return json(r, 200, { "cache-control": "no-store" });
  }

  if (ruta === "/token") {
    if (request.method !== "POST") return new Response(null, { status: 405, headers: { allow: "POST", ...CORS } });
    let f = {};
    try {
      const tipo = request.headers.get("content-type") || "";
      if (tipo.includes("application/json")) f = await request.json();
      else f = Object.fromEntries(new URLSearchParams(await request.text()));
    } catch { return errorOAuth({ error: "invalid_request", error_description: "Cuerpo inválido" }, CORS); }
    const basic = (request.headers.get("authorization") || "").match(/^Basic\s+(\S+)$/i);
    if (basic) {
      try {
        const [id, sec] = atob(basic[1]).split(":").map((x) => decodeURIComponent(x));
        f.client_id = f.client_id || id; f.client_secret = sec;
      } catch { return errorOAuth({ error: "invalid_client", status: 401 }, CORS); }
    }
    const campos = ["grant_type", "code", "code_verifier", "redirect_uri", "refresh_token", "client_id", "client_secret"];
    const limpio = Object.fromEntries(campos.filter((k) => typeof f[k] === "string").map((k) => [k, f[k].slice(0, 600)]));
    const r = await dob(env).token(limpio);
    return r.error ? errorOAuth(r, CORS) : json(r, 200, { "cache-control": "no-store", pragma: "no-cache", ...CORS });
  }
  return null;
}

// ---------- puente directo: entrada de las teles (revisión sin estado, antes del DO) ----------
async function limite(env, request) {
  if (!env.LIMITE || typeof env.LIMITE.limit !== "function") return true;
  try { return (await env.LIMITE.limit({ key: request.headers.get("cf-connecting-ip") || "?" })).success; }
  catch { return true; }
}

async function nonceTele(request, env) {
  if (request.method !== "POST") return new Response(null, { status: 405, headers: { allow: "POST" } });
  if (!env.NONCE_KEY || !env.MAMA_PUB) return new Response("No", { status: 503 });
  if (!(await limite(env, request))) return new Response("Calma", { status: 429 });
  return json({ nonce: await nuevoNonce(env.NONCE_KEY), ahora: Math.floor(Date.now() / 1000) });
}

async function entradaTele(request, env, url) {
  if ((request.headers.get("upgrade") || "").toLowerCase() !== "websocket") return new Response("Falta WebSocket", { status: 426 });
  if (!(await limite(env, request))) return new Response("Calma", { status: 429 });
  const r = await revisarTele(request.headers, {
    mamaPub: env.MAMA_PUB, nonceKey: env.NONCE_KEY, host: url.host, nMin: parseInt(env.N_MIN || "0", 10) || 0 });
  if (!r.ok) { console.log("tele rechazada: " + r.motivo); return new Response("No", { status: 401 }); }
  return env.TELEFONO.get(env.TELEFONO.idFromName("nacho")).fetch(new Request("https://do/tele", {
    // en base64: un encabezado solo acepta Latin-1 y el nombre de la tele puede traer emojis
    headers: { upgrade: "websocket", "x-mochi-rol": "tele", "x-mochi-tele": b64uEnc(new TextEncoder().encode(JSON.stringify(r.tele))) } }));
}

// ---------- 1.15: Casa, el camino entre Mochi TV y sus teles (reglas en casa.js) ----------
async function entradaCasa(request, env, url) {
  if ((request.headers.get("upgrade") || "").toLowerCase() !== "websocket") return new Response("Falta WebSocket", { status: 426 });
  if (!(await limite(env, request))) return new Response("Calma", { status: 429 });
  const r = await casa.revisar(request.headers, { mamaPub: env.MAMA_PUB, nonceKey: env.NONCE_KEY, host: url.host });
  if (!r.ok) { console.log("casa, rechazado: " + r.motivo); return new Response("No", { status: 401 }); }
  // pedido nuevo: el DO confía en x-mochi-quien porque únicamente lo arma este Worker
  return env.CASA.get(env.CASA.idFromName("nacho")).fetch(new Request("https://do/casa", {
    headers: { upgrade: "websocket", "x-mochi-quien": JSON.stringify(r.quien) } }));
}

export class Casa extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    let push = null;
    try { if (env.FIREBASE_SERVICE_ACCOUNT) push = crearPush(env.FIREBASE_SERVICE_ACCOUNT); } catch { console.log("FCM: la cuenta de servicio no sirve"); }
    this.nucleo = new casa.Nucleo(ctx, push);
    ctx.setWebSocketAutoResponse(new WebSocketRequestResponsePair("ping", "pong"));
  }
  async fetch(request) {
    const q = JSON.parse(request.headers.get("x-mochi-quien"));
    if (!(await this.nucleo.admitir(q))) return new Response("No", { status: 401 });
    const par = new WebSocketPair();
    this.ctx.acceptWebSocket(par[1], [q.rol === "mama" ? "mama" : "tele:" + q.id]);
    await this.nucleo.entrar(par[1], q);
    return new Response(null, { status: 101, webSocket: par[0] });
  }
  webSocketMessage(ws, data) { return this.nucleo.mensaje(ws, data); }
  async webSocketClose(ws, code) {
    try { ws.close(code === 1005 || code === 1006 ? 1000 : code, "chao"); } catch {}
    await this.nucleo.avisarEstado();
  }
  async webSocketError() {}
  alarm() { return this.nucleo.alarma(); }
}

// ---------- el celular y las teles: conexiones WebSocket hibernables, separadas por etiqueta ----------
// Etiquetas: el celular lleva "telefono"; cada tele "tele" y "tele:<id>". Una conexión por etiqueta.
export class Telefono extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    this.pendientes = new Map();
    // el «ping» del celular se contesta sin despertar al objeto: no gasta cuota mientras no pasa nada
    ctx.setWebSocketAutoResponse(new WebSocketRequestResponsePair("ping", "pong"));
  }

  async fetch(request) {
    const rol = request.headers.get("x-mochi-rol");
    if (rol === "tele") return this.entrarTele(JSON.parse(new TextDecoder().decode(b64uDec(request.headers.get("x-mochi-tele")))));
    if (rol !== "telefono") return new Response("No", { status: 400 });
    const par = new WebSocketPair();
    // un solo celular a la vez: el nuevo reemplaza al anterior (las teles no se tocan)
    this.telesCache = null;
    for (const viejo of this.socketsTelefono()) { try { viejo.close(4000, "otra conexión"); } catch {} }
    this.ctx.acceptWebSocket(par[1], ["telefono"]);
    // 1.7: apenas conecta, el celular recibe las IA, sus interruptores y las solicitudes esperando
    try { par[1].send(JSON.stringify(await acceso.estadoIas(this.ctx.storage))); } catch {}
    return new Response(null, { status: 101, webSocket: par[0] });
  }

  // los sockets del celular (los aceptados antes de la 1.2 no tienen etiqueta: tampoco son teles)
  socketsTelefono() {
    return this.ctx.getWebSockets().filter((ws) => !this.ctx.getTags(ws).includes("tele"));
  }

  async entrarTele(t) {
    const ahora = Math.floor(Date.now() / 1000);
    const clave = "nonce:" + t.nonce;
    const atributos = { id: t.id, nombre: t.nombre, n: t.n, hasta: t.hasta, defecto: t.defecto, apps_ok: t.apps_ok, seq: 0, desde: ahora };
    if (JSON.stringify(atributos).length > 1900) return new Response("No", { status: 401 });
    // nonce de un solo uso (vale 30 s: se guarda 2 min) y n que solo sube; se revisa todo antes de gastar nada
    if (await this.ctx.storage.get(clave)) return new Response("No", { status: 401 });
    const nmax = (await this.ctx.storage.get("nmax:" + t.id)) || 0;
    if (t.n < nmax) return new Response("No", { status: 401 });
    await this.ctx.storage.put({ [clave]: ahora + 120, ["nmax:" + t.id]: Math.max(nmax, t.n) });
    // una sola tele por defecto: si esta lo es, las demás dejan de serlo
    if (t.defecto) for (const ws of this.ctx.getWebSockets("tele")) {
      const at = ws.deserializeAttachment();
      if (at && at.id !== t.id && at.defecto) ws.serializeAttachment({ ...at, defecto: false });
    }
    for (const vieja of this.ctx.getWebSockets("tele:" + t.id)) { try { vieja.close(4000, "otra conexión"); } catch {} }
    this.cortarPendientes("tele:" + t.id);
    const par = new WebSocketPair();
    this.ctx.acceptWebSocket(par[1], ["tele", "tele:" + t.id]);
    try { par[1].serializeAttachment(atributos); }
    catch { try { par[1].close(1011, "error"); } catch {} return new Response("No", { status: 500 }); }
    await this.programarAlarma(t.hasta * 1000);
    return new Response(null, { status: 101, webSocket: par[0] });
  }

  async programarAlarma(ms) {
    const actual = await this.ctx.storage.getAlarm();
    const proxima = Math.min(ms, Date.now() + 60 * 60_000);   // también limpia nonces viejos (sin despertar seguido)
    if (!actual || actual > proxima) await this.ctx.storage.setAlarm(proxima);
  }

  // cierra las teles con boleto vencido y borra los nonces usados
  async alarm() {
    const ahora = Math.floor(Date.now() / 1000);
    let proxima = Infinity;
    for (const ws of this.ctx.getWebSockets("tele")) {
      const at = ws.deserializeAttachment() || {};
      if (!at.hasta || at.hasta <= ahora) { try { ws.close(4401, "boleto vencido"); } catch {} }
      else proxima = Math.min(proxima, at.hasta * 1000);
    }
    const nonces = await this.ctx.storage.list({ prefix: "nonce:" });
    const viejos = [...nonces].filter(([, v]) => v < ahora).map(([k]) => k);
    for (let i = 0; i < viejos.length; i += 128) await this.ctx.storage.delete(viejos.slice(i, i + 128));
    if (proxima !== Infinity || nonces.size > viejos.length) await this.ctx.storage.setAlarm(Math.min(proxima, Date.now() + 60 * 60_000));
  }

  /** Teles conectadas directo (lo que Claude puede ver de cada una). */
  // viva = abierta y con ping hace < 150 s (la Hija hace ping cada 60–120 s). Una que la tele cerró puede seguir
  // en la lista del DO como abierta; si no hay ping, se cierra aquí.
  viva(ws) {
    if (ws.readyState !== 1) return false;
    const at = ws.deserializeAttachment() || {};
    let ultimo = (at.desde || 0) * 1000;
    try { const t = this.ctx.getWebSocketAutoResponseTimestamp(ws); if (t) ultimo = Math.max(ultimo, t.getTime()); } catch {}
    if (Date.now() - ultimo < 150_000) return true;
    try { ws.close(4408, "sin ping"); } catch {}
    return false;
  }

  async telesDirecto() {
    const ahora = Math.floor(Date.now() / 1000);
    // solo las abiertas: una que la tele ya cerró puede seguir un rato en la lista
    return this.ctx.getWebSockets("tele").filter((ws) => this.viva(ws)).map((ws) => ws.deserializeAttachment() || {})
      .filter((at) => at.id && at.hasta > ahora)
      .map(({ id, nombre, defecto, hasta, apps_ok }) => ({ id, nombre, defecto, hasta, apps_ok }));
  }

  async ejecutarTele(id, cmd, args) {
    const ws = this.ctx.getWebSockets("tele:" + id).filter((x) => this.viva(x)).pop();
    const at = ws && ws.deserializeAttachment();
    if (!ws || !at || at.hasta <= Math.floor(Date.now() / 1000)) return { ok: false, error: "Esa tele no está conectada directo." };
    const seq = (at.seq || 0) + 1;
    ws.serializeAttachment({ ...at, seq });
    return this.enviar(ws, "tele:" + id, { t: "cmd", seq, cmd, args, hasta: Date.now() + ESPERA_MS }, "La tele no contestó a tiempo.");
  }

  async ejecutar(op, args) {
    // 1.6: la lista de teles del celular casi no cambia: se guarda 20 s en memoria (ahorra un viaje al celular por orden con
    // nombre). Se borra cuando el celular se reconecta o se corta, para no mandar a un lugar que cambió.
    if (op === "teles" && this.telesCache && Date.now() - this.telesCache.at < 20_000) return this.telesCache.r;
    // el más nuevo que siga abierto (uno recién reemplazado puede seguir en la lista un momento)
    const ws = this.socketsTelefono().filter((x) => x.readyState === 1).pop();
    if (!ws) return { ok: false, error: "Mochi Puente no está conectado. Abre Mochi Puente en el celular (y revisa que tenga internet)." };
    const r = await this.enviar(ws, "telefono", { t: "cmd", op, args }, "El celular no contestó a tiempo.");
    if (op === "teles") this.telesCache = r.ok ? { at: Date.now(), r } : null;
    return r;
  }

  /** 1.6: las últimas 30 órdenes a teles con el tiempo de cada tramo (sin argumentos: ni enlaces ni búsquedas). */
  async anotarTiempo(fila) {
    const lista = (await this.ctx.storage.get("tiempos")) || [];
    lista.push(fila);
    await this.ctx.storage.put("tiempos", lista.slice(-30));
  }
  async tiempos() {   // solo las de las últimas 24 h
    const desde = Date.now() - 24 * 3600_000;
    return ((await this.ctx.storage.get("tiempos")) || []).filter((f) => f && f.at >= desde);
  }

  // manda una orden y espera la respuesta con el mismo id, que debe llegar por el mismo socket
  enviar(ws, quien, mensaje, sinRespuesta) {
    const id = crypto.randomUUID();
    const respuesta = new Promise((resolve) => {
      const t = setTimeout(() => { this.pendientes.delete(id); resolve({ ok: false, error: sinRespuesta }); }, ESPERA_MS);
      this.pendientes.set(id, { quien, fin: (r) => { clearTimeout(t); resolve(r); } });
    });
    try { ws.send(JSON.stringify({ ...mensaje, id })); }
    catch { this.pendientes.delete(id); return Promise.resolve({ ok: false, error: "Se cortó la conexión." }); }
    return respuesta;
  }

  quienEs(ws) {
    const tags = this.ctx.getTags(ws);
    return tags.find((x) => x.startsWith("tele:")) || "telefono";
  }

  async webSocketMessage(ws, data) {
    const largo = typeof data === "string" ? data.length : data.byteLength;
    if (largo > MAX_MSG) { try { ws.close(1009, "muy grande"); } catch {} return; }
    let m;
    try { m = JSON.parse(typeof data === "string" ? data : new TextDecoder().decode(data)); } catch { return; }
    if (m && (m.t === "ia" || m.t === "aprobar" || m.t === "ias?" || m.t === "ventana")) {
      // solo el celular (entró con PHONE_KEY) maneja los interruptores y aprueba IA; una tele no puede
      if (this.quienEs(ws) === "telefono") await this.mensajeCelular(m);
      return;
    }
    const p = m && m.t === "res" && this.pendientes.get(m.id);
    if (!p || p.quien !== this.quienEs(ws)) return;   // una tele no puede contestar por el celular ni por otra tele
    this.pendientes.delete(m.id);
    p.fin({ ok: !!m.ok, data: m.data, error: typeof m.error === "string" ? m.error.slice(0, 300) : m.error ? "error de la tele" : undefined });
  }

  // los pedidos que esperaban a un socket que ya no está fallan al tiro (no esperan los 25 s)
  cortarPendientes(quien) {
    for (const [id, p] of this.pendientes) if (p.quien === quien) {
      this.pendientes.delete(id);
      p.fin({ ok: false, error: "Se cortó la conexión." });
    }
  }

  async webSocketClose(ws, code) { if (this.quienEs(ws) === "telefono") this.telesCache = null; this.cortarPendientes(this.quienEs(ws)); try { ws.close(code === 1005 || code === 1006 ? 1000 : code, "chao"); } catch {} }
  async webSocketError() {}

  // ---------- 1.7: acceso de las IA (OAuth). Los errores vuelven como datos: RPC no conserva los campos del error ----------
  async oauth(fn) {
    try { return await fn(); }
    catch (e) {
      if (e instanceof acceso.ErrorOAuth) return { error: e.error, error_description: e.message, status: e.status, redirigir: e.redirigir };
      throw e;
    }
  }
  registrar(body) { return this.oauth(() => acceso.registrar(this.ctx.storage, body)); }
  token(f) { return this.oauth(() => acceso.token(this.ctx.storage, f)); }
  revisarToken(t) { return acceso.revisarToken(this.ctx.storage, t); }
  permisos(prov) { return acceso.permisosDe(this.ctx.storage, prov); }
  estadoSolicitud(id, nav) { return acceso.estadoSolicitud(this.ctx.storage, id, nav); }
  async nuevaSolicitud(p) {
    const r = await this.oauth(() => acceso.nuevaSolicitud(this.ctx.storage, p));
    if (r.error) return r;
    await this.avisarIas();
    return { id: r.id, codigo: r.codigo, ia: acceso.NOMBRES[r.prov], cliente: r.cliente, host: r.host, vence: r.vence,
      celular: this.socketsTelefono().some((x) => x.readyState === 1) };
  }

  async avisarIas() {
    const ws = this.socketsTelefono().filter((x) => x.readyState === 1);
    if (!ws.length) return;
    const msg = JSON.stringify(await acceso.estadoIas(this.ctx.storage));
    for (const x of ws) { try { x.send(msg); } catch {} }
  }

  async mensajeCelular(m) {
    if (m.t === "aprobar") await acceso.decidir(this.ctx.storage, m.id, m.ok === true);
    else if (m.t === "ia") await acceso.accionIa(this.ctx.storage, m.accion, m.id);
    else if (m.t === "ventana") await acceso.abrirVentana(this.ctx.storage, m.minutos);
    await this.avisarIas();
  }

  // metadatos de canciones vistas, para que Claude pueda pasar solo ids
  async recordar(canciones) {
    const filas = {};
    for (const c of canciones || []) if (c && c.id) filas["s:" + c.id] = {
      id: c.id, title: c.title || "", duration: c.duration ?? -1, thumbnailUrl: c.thumbnailUrl || null,
      explicit: !!c.explicit, artists: (c.artists || []).map((x) => ({ id: x.id || null, name: x.name || "" })),
      ...(c.album && c.album.id ? { album: { id: c.album.id, title: c.album.title || "" } } : {}) };
    const claves = Object.keys(filas);
    for (let i = 0; i < claves.length; i += 100) {
      const trozo = {};
      for (const k of claves.slice(i, i + 100)) trozo[k] = filas[k];
      await this.ctx.storage.put(trozo);
    }
  }

  async resolver(ids) {
    const limpios = (ids || []).map(String).filter(Boolean).slice(0, 200);
    const encontrados = new Map();
    for (let i = 0; i < limpios.length; i += 128) {
      const m = await this.ctx.storage.get(limpios.slice(i, i + 128).map((x) => "s:" + x));
      for (const [k, v] of m) encontrados.set(k, v);
    }
    return limpios.map((id) => encontrados.get("s:" + id) || { id, title: "", duration: -1, artists: [] });
  }
}
