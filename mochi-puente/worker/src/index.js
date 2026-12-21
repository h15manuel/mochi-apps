// Mochi Puente — conector MCP para Claude.
// Claude habla con /mcp/<MCP_KEY>; la app Mochi Puente del celular se conecta a /telefono por WebSocket
// (con PHONE_KEY) y hace lo que pide cada módulo. Las claves no viven en el repo: MCP_KEY y PHONE_KEY
// son secretos del Worker (los carga el workflow desde los secretos de GitHub).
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
import { RUTA as RUTA_TELE, nuevoNonce, revisarTele, b64uEnc, b64uDec } from "./tele-auth.js";

const MODULOS = [puente, mochy, youtube, tele, tmplayer];
const VERSION = "1.6.0";
const PROTOCOLOS = ["2025-11-25", "2025-06-18", "2025-03-26", "2024-11-05"];
const ESPERA_MS = 25_000;
const MAX_MSG = 2 * 1024 * 1024;   // tope por mensaje de una tele o del celular

const HERRAMIENTAS = MODULOS.flatMap((m) => m.herramientas);
const DUENO = new Map(MODULOS.flatMap((m) => m.herramientas.map((h) => [h.name, m])));
// Instrucciones del servidor: cualquier cliente MCP (Claude, ChatGPT u otro) las recibe en «initialize» y con eso sabe
// usar las herramientas sin que Nacho le explique nada. Cada módulo aporta las suyas.
const INSTRUCCIONES = "Conector de Mochi Puente: maneja por comandos las apps de Nacho, en su celular (Mochy Music, Mochi Tube) " +
  "y en sus teles (Mochi TV y Mochi Hija). Cada acción es una herramienta con argumentos validados; no existen órdenes libres. " +
  "Celular o tele: si Nacho dice 'en la tele' (o nombra una tele) usa las herramientas *_tele; si no, las del celular. " +
  MODULOS.map((m) => m.instrucciones).join(" ") + " Responde en español de Chile, con tú, corto.";

function igual(a, b) {
  const x = new TextEncoder().encode(a || ""), y = new TextEncoder().encode(b || "");
  if (x.length !== y.length || x.length === 0) return false;
  let d = 0;
  for (let i = 0; i < x.length; i++) d |= x[i] ^ y[i];
  return d === 0;
}
const json = (o, status = 200) => new Response(JSON.stringify(o), { status, headers: { "content-type": "application/json" } });

async function usarHerramienta(env, nombre, args, ec) {
  const modulo = DUENO.get(nombre);
  if (!modulo) throw new Error("Herramienta desconocida: " + nombre);
  const tel = env.TELEFONO.get(env.TELEFONO.idFromName("nacho"));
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
      const r = op === "tele" ? await medir("celular", a.cmd, () => tel.ejecutar(op, a)) : await tel.ejecutar(op, a);
      if (!r.ok) throw new Error(r.error || "Mochi Puente no respondió");
      return r.data || {};
    },
    // puente directo: las teles conectadas solas a Cloudflare
    telesDirecto: () => tel.telesDirecto(),
    pedirTele: async (id, cmd, a = {}) => {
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
async function mcp(request, env, ec) {
  if (request.method === "GET") return new Response("Usa POST", { status: 405, headers: { allow: "POST" } });
  if (request.method === "DELETE") return new Response(null, { status: 204 });
  if (request.method !== "POST") return new Response(null, { status: 405 });
  let msg;
  try { msg = await request.json(); } catch { return json({ jsonrpc: "2.0", id: null, error: { code: -32700, message: "JSON inválido" } }, 400); }
  const lote = Array.isArray(msg) ? msg : [msg];
  const respuestas = [];
  for (const m of lote) if (m && m.id !== undefined && m.id !== null) respuestas.push(await responder(m, env, ec));
  if (!respuestas.length) return new Response(null, { status: 202 });
  return json(Array.isArray(msg) ? respuestas : respuestas[0]);
}

async function responder(m, env, ec) {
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
      try {
        const r = await usarHerramienta(env, m.params && m.params.name, (m.params && m.params.arguments) || {}, ec);
        if (r && typeof r === "object" && r.imagen)   // captura de la tele
          return ok({ content: [{ type: "image", data: r.imagen, mimeType: "image/jpeg" }, { type: "text", text: String(r.texto || "") }] });
        return ok({ content: [{ type: "text", text: String(r ?? "Listo.") }] });
      } catch (e) {
        return ok({ content: [{ type: "text", text: "No se pudo: " + (e && e.message ? e.message : String(e)) }], isError: true });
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
    if (partes[0] === "mcp") {
      if (!igual(partes[1], env.MCP_KEY)) return new Response("No", { status: 404 });
      return mcp(request, env, ec);
    }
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
    if (url.pathname === "/") return new Response("Mochi Puente " + VERSION, { headers: { "content-type": "text/plain; charset=utf-8" } });
    return new Response("No", { status: 404 });
  },
};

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
