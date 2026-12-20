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

const MODULOS = [puente, mochy, youtube, tele];
const VERSION = "1.1.0";
const PROTOCOLOS = ["2025-11-25", "2025-06-18", "2025-03-26", "2024-11-05"];
const ESPERA_MS = 25_000;

const HERRAMIENTAS = MODULOS.flatMap((m) => m.herramientas);
const DUENO = new Map(MODULOS.flatMap((m) => m.herramientas.map((h) => [h.name, m])));
const INSTRUCCIONES = "Conector de Mochi Puente: maneja apps del celular de Nacho. " +
  MODULOS.map((m) => m.instrucciones).join(" ") + " Responde en español chileno, corto.";

function igual(a, b) {
  const x = new TextEncoder().encode(a || ""), y = new TextEncoder().encode(b || "");
  if (x.length !== y.length || x.length === 0) return false;
  let d = 0;
  for (let i = 0; i < x.length; i++) d |= x[i] ^ y[i];
  return d === 0;
}
const json = (o, status = 200) => new Response(JSON.stringify(o), { status, headers: { "content-type": "application/json" } });

async function usarHerramienta(env, nombre, args) {
  const modulo = DUENO.get(nombre);
  if (!modulo) throw new Error("Herramienta desconocida: " + nombre);
  const tel = env.TELEFONO.get(env.TELEFONO.idFromName("nacho"));
  const ctx = {
    pedir: async (op, a = {}) => {
      const r = await tel.ejecutar(op, a);
      if (!r.ok) throw new Error(r.error || "Mochi Puente no respondió");
      return r.data || {};
    },
    recordar: (canciones) => tel.recordar(canciones),
    resolver: (ids) => tel.resolver(ids),
  };
  return modulo.usar(nombre, args, ctx);
}

// ---------- MCP (HTTP con JSON, sin SSE) ----------
async function mcp(request, env) {
  if (request.method === "GET") return new Response("Usa POST", { status: 405, headers: { allow: "POST" } });
  if (request.method === "DELETE") return new Response(null, { status: 204 });
  if (request.method !== "POST") return new Response(null, { status: 405 });
  let msg;
  try { msg = await request.json(); } catch { return json({ jsonrpc: "2.0", id: null, error: { code: -32700, message: "JSON inválido" } }, 400); }
  const lote = Array.isArray(msg) ? msg : [msg];
  const respuestas = [];
  for (const m of lote) if (m && m.id !== undefined && m.id !== null) respuestas.push(await responder(m, env));
  if (!respuestas.length) return new Response(null, { status: 202 });
  return json(Array.isArray(msg) ? respuestas : respuestas[0]);
}

async function responder(m, env) {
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
        const r = await usarHerramienta(env, m.params && m.params.name, (m.params && m.params.arguments) || {});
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
  async fetch(request, env) {
    const url = new URL(request.url);
    const partes = url.pathname.split("/").filter(Boolean);
    if (partes[0] === "mcp") {
      if (!igual(partes[1], env.MCP_KEY)) return new Response("No", { status: 404 });
      return mcp(request, env);
    }
    if (partes[0] === "telefono" && partes.length === 1) {
      const auth = request.headers.get("authorization") || "";
      if (!igual(auth.replace(/^Bearer\s+/i, ""), env.PHONE_KEY)) return new Response("No", { status: 401 });
      if ((request.headers.get("upgrade") || "").toLowerCase() !== "websocket") return new Response("Falta WebSocket", { status: 426 });
      return env.TELEFONO.get(env.TELEFONO.idFromName("nacho")).fetch(request);
    }
    if (url.pathname === "/") return new Response("Mochi Puente " + VERSION, { headers: { "content-type": "text/plain; charset=utf-8" } });
    return new Response("No", { status: 404 });
  },
};

// ---------- el celular: una conexión WebSocket hibernable ----------
export class Telefono extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    this.pendientes = new Map();
    // el «ping» del celular se contesta sin despertar al objeto: no gasta cuota mientras no pasa nada
    ctx.setWebSocketAutoResponse(new WebSocketRequestResponsePair("ping", "pong"));
  }

  async fetch() {
    const par = new WebSocketPair();
    // un solo celular a la vez: el nuevo reemplaza al anterior
    for (const viejo of this.ctx.getWebSockets()) { try { viejo.close(4000, "otra conexión"); } catch {} }
    this.ctx.acceptWebSocket(par[1]);
    return new Response(null, { status: 101, webSocket: par[0] });
  }

  async ejecutar(op, args) {
    const ws = this.ctx.getWebSockets()[0];
    if (!ws) return { ok: false, error: "Mochi Puente no está conectado. Abre Mochi Puente en el celular (y revisa que tenga internet)." };
    const id = crypto.randomUUID();
    const respuesta = new Promise((resolve) => {
      const t = setTimeout(() => { this.pendientes.delete(id); resolve({ ok: false, error: "El celular no contestó a tiempo." }); }, ESPERA_MS);
      this.pendientes.set(id, (r) => { clearTimeout(t); resolve(r); });
    });
    try { ws.send(JSON.stringify({ t: "cmd", id, op, args })); }
    catch { this.pendientes.delete(id); return { ok: false, error: "Se cortó la conexión con el celular." }; }
    return respuesta;
  }

  async webSocketMessage(ws, data) {
    let m;
    try { m = JSON.parse(typeof data === "string" ? data : new TextDecoder().decode(data)); } catch { return; }
    if (m.t === "res" && this.pendientes.has(m.id)) {
      const fin = this.pendientes.get(m.id);
      this.pendientes.delete(m.id);
      fin({ ok: !!m.ok, data: m.data, error: m.error });
    }
  }

  async webSocketClose(ws, code) { try { ws.close(code === 1005 || code === 1006 ? 1000 : code, "chao"); } catch {} }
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
