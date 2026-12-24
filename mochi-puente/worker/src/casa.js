// Casa (1.15, protocolos 24 y 25): el camino entre Mochi TV (Mamá, en el celular) y sus Mochi Hija cuando no están en el mismo
// Wi‑Fi. Reemplaza a los bots de Telegram. No tiene nada que ver con lo que usa la IA (/tele/v1 y /mcp): otra ruta, otro
// Durable Object y otra etiqueta de firma, así lo firmado para un lado no sirve en el otro.
//
// Lo que pasa por aquí son sobres cifrados con una clave que Cloudflare no tiene (Sobre.java). Este código solo sabe qué
// aparato habla y qué canal muestra cada tele («p», para que dos teles no abran el mismo directo).
//
// Reglas:
//  - Mochi TV entra con su llave (MAMA_PUB). Una tele entra con la suya, y solo si Mochi TV la registró.
//  - Solo Mochi TV manda órdenes. Una tele contesta y avisa; nunca le habla a otra (de ella solo sale «qué muestro»).
//  - Las órdenes no se guardan: si la tele no está conectada, se dice al tiro. Los avisos esperan al celular hasta 24 h.
//  - 1.16: si hay un aviso que mostrar, se le pide a Google que despierte al celular (fcm.js). Mochi TV se conecta, los recoge y se va.
//
// Sin nada de Cloudflare en este archivo, para poder probarlo con node --test. La clase del Durable Object está en index.js.
import { nonceValido, llavePublica, firmaValida } from "./tele-auth.js";

export const RUTA = "/casa/v1";
export const ETIQUETA = "mochi-casa-v1";
const ID_RE = /^[A-Za-z0-9_-]{4,40}$/;          // id de la Hija (deviceId)
const PEDIDO_RE = /^[a-f0-9]{8,40}$/;           // id de cada orden
const AVISO_RE = /^[a-f0-9]{1,16}$/;             // id que le pone la tele a su aviso
const PUB_RE = /^[A-Za-z0-9_-]{100,200}$/;
export const MAX_MSG = 1024 * 1024;             // orden con un trozo de APK, o una captura
export const MAX_AVISO = 256 * 1024;            // aviso con foto de 640 px
const MAX_LISTA = 64 * 1024;
export const MAX_AVISOS = 200;
export const GUARDA_MS = 24 * 3600_000;
const MAX_TELES = 10;
const MUESTRA_MS = 25 * 60_000;                 // lo que vale «muestro tal canal» si la tele no lo repite (Peers.java)
const PUSH_RE = /^[A-Za-z0-9_:.-]{20,1000}$/;     // el token que Google le da a Mochi TV
const PUSH_JUNTOS_MS = 5000;                    // varios avisos seguidos: un solo «despierta»
const PUSH_INTENTOS = 5;
const MUDA_MS = 26 * 60_000;                    // una tele manda su pulso cada 10 min; Mochi TV avisa desde los 25
const VIVA_MS = 150_000;                        // las dos apps hacen ping a los 40 s de silencio

const objeto = (x) => x && typeof x === "object" && !Array.isArray(x);

/**
 * Revisión sin estado, antes de tocar el Durable Object. El aparato firma «nonce|rol|id|host|ETIQUETA» con su llave.
 * Una tele trae su llave pública: si es la registrada lo decide el Durable Object, que es quien tiene la lista.
 */
export async function revisar(headers, { mamaPub, nonceKey, host, ahoraSeg = Math.floor(Date.now() / 1000) }) {
  const mal = (motivo) => ({ ok: false, motivo });
  if (!mamaPub || !nonceKey) return mal("sin configurar");
  const rol = headers.get("x-mochi-rol") || "", id = headers.get("x-mochi-id") || "";
  const nonce = headers.get("x-mochi-nonce") || "", firma = headers.get("x-mochi-firma") || "";
  if (rol !== "mama" && rol !== "tele") return mal("rol");
  if (rol === "mama" ? id !== "mama" : !ID_RE.test(id) || id === "mama") return mal("id");
  if (!nonce || !firma || firma.length > 120) return mal("faltan datos");
  if ((await nonceValido(nonceKey, nonce, ahoraSeg)) === null) return mal("nonce");
  const pub = rol === "mama" ? mamaPub : headers.get("x-mochi-pub") || "";
  if (rol === "tele" && !PUB_RE.test(pub)) return mal("pub");
  let llave;
  try { llave = await llavePublica(pub); } catch { return mal("pub inválida"); }
  if (!(await firmaValida(llave, firma, [nonce, rol, id, host, ETIQUETA].join("|")))) return mal("firma");
  return { ok: true, quien: { rol, id, nonce, ...(rol === "tele" ? { pub } : {}) } };
}

/** Lo único legible de un aviso: qué directo muestra esa tele. Se arma de nuevo, sin copiar nada más. */
export function muestraLimpia(p) {
  if (!objeto(p)) return null;
  const ch = typeof p.ch === "string" ? p.ch.toLowerCase() : "";
  if (!ch) return {};
  if ((p.pf !== "twitch" && p.pf !== "kick") || !/^[a-z0-9_-]{2,40}$/.test(ch)) return null;
  return { pf: p.pf, ch, since: Number.isSafeInteger(p.since) && p.since > 0 ? p.since : 0, manual: p.manual === true };
}

/** Lo que hace el Durable Object. ctx: el de Cloudflare (o uno de mentira en las pruebas). */
export class Nucleo {
  /** push(token, datos): ver fcm.js. Sin él todo funciona igual, pero el celular tiene que estar conectado. */
  constructor(ctx, push = null) { this.ctx = ctx; this.push = push; this.ultimoPush = 0; }

  get st() { return this.ctx.storage; }

  viva(ws) {
    if (ws.readyState !== 1) return false;
    const at = ws.deserializeAttachment() || {};
    let ultimo = at.desde || 0;
    try { const t = this.ctx.getWebSocketAutoResponseTimestamp(ws); if (t) ultimo = Math.max(ultimo, t.getTime()); } catch {}
    if (Date.now() - ultimo < VIVA_MS) return true;
    try { ws.close(4408, "sin ping"); } catch {}
    return false;
  }

  socket(etiqueta) { return this.ctx.getWebSockets(etiqueta).filter((ws) => this.viva(ws)).pop() || null; }
  /** El celular dormido deja de hacer ping, pero un mensaje lo despierta: se le habla mientras el socket siga abierto. */
  mama() { return this.ctx.getWebSockets("mama").filter((ws) => ws.readyState === 1).pop() || null; }
  mandar(ws, m) { try { ws.send(JSON.stringify(m)); return true; } catch { return false; } }
  async teles() { return (await this.st.get("teles")) || {}; }

  /** ¿Puede entrar? Gasta el nonce. Devuelve true o false. */
  async admitir(q) {
    const clave = "nonce:" + q.nonce;
    if (await this.st.get(clave)) return false;
    if (q.rol === "tele" && (await this.teles())[q.id] !== q.pub) return false;
    await this.st.put(clave, Date.now() + 120_000);
    if (!(await this.st.getAlarm())) await this.st.setAlarm(Date.now() + 3600_000);
    return true;
  }

  /** Socket ya aceptado por index.js: queda como el único de ese aparato y recibe lo que tenía pendiente. */
  async entrar(ws, q) {
    const etiqueta = q.rol === "mama" ? "mama" : "tele:" + q.id;
    for (const viejo of this.ctx.getWebSockets(etiqueta)) if (viejo !== ws) { try { viejo.close(4000, "otra conexión"); } catch {} }
    ws.serializeAttachment({ rol: q.rol, id: q.id, desde: Date.now() });
    if (q.rol === "mama") {
      await this.avisarEstado();
      for (const [clave, a] of await this.pendientes()) this.mandar(ws, { t: "aviso", n: clave.slice(2), de: a.de, m: a.m });
      this.mandar(ws, { t: "fin" });   // 1.16: ya recibió todo lo que estaba esperando
    } else {
      const lista = await this.st.get("lista:" + q.id);
      if (lista) this.mandar(ws, { t: "lista", m: lista });
      for (const [clave, v] of await this.st.list({ prefix: "muestra:" })) {
        const de = clave.slice(8);
        if (de !== q.id && Date.now() - v.at < MUESTRA_MS) this.mandar(ws, { t: "muestra", de, p: v.p });
      }
      await this.avisarEstado();
    }
  }

  async avisarEstado() {
    const mama = this.mama();
    if (mama) this.mandar(mama, { t: "estado", teles: Object.keys(await this.teles()).map((id) => ({ id, on: !!this.socket("tele:" + id) })) });
  }

  /** Avisos guardados que todavía valen, del más viejo al más nuevo. Bota los vencidos. */
  async pendientes() {
    const todos = [...await this.st.list({ prefix: "a:" })];
    const vence = Date.now() - GUARDA_MS;
    const viejos = todos.filter(([, a]) => a.at < vence).map(([k]) => k);
    await this.borrar(viejos);
    return todos.filter(([, a]) => a.at >= vence);
  }

  async borrar(claves) { for (let i = 0; i < claves.length; i += 128) await this.st.delete(claves.slice(i, i + 128)); }

  async mensaje(ws, data) {
    const at = ws.deserializeAttachment() || {};
    if (typeof data !== "string" || data.length > MAX_MSG) { try { ws.close(1009, "muy grande"); } catch {} return; }
    let m;
    try { m = JSON.parse(data); } catch { return; }
    if (!objeto(m)) return;
    if (at.rol === "mama") return this.deMama(ws, m);
    // una tele quitada mientras seguía conectada ya no puede hacer nada
    if (at.rol === "tele" && (await this.teles())[at.id]) return this.deTele(at.id, m);
    try { ws.close(4403, "no registrada"); } catch {}
  }

  async deMama(ws, m) {
    switch (m.t) {
      case "teles": return this.registrar(m.teles);
      case "orden": {
        if (typeof m.id !== "string" || !PEDIDO_RE.test(m.id) || typeof m.m !== "string" || typeof m.to !== "string" || !ID_RE.test(m.to)) return;
        const tele = (await this.teles())[m.to] ? this.socket("tele:" + m.to) : null;
        const orden = { t: "orden", id: m.id, m: m.m, ...(typeof m.b === "string" ? { b: m.b } : {}) };
        if (!tele || !this.mandar(tele, orden)) this.mandar(ws, { t: "no", id: m.id });
        return;
      }
      case "lista": {
        if (typeof m.m !== "string" || m.m.length > MAX_LISTA || typeof m.to !== "string" || !(await this.teles())[m.to]) return;
        await this.st.put("lista:" + m.to, m.m);
        const tele = this.socket("tele:" + m.to);
        if (tele) this.mandar(tele, { t: "lista", m: m.m });
        return;
      }
      case "push": {   // 1.16: con qué token despertar al celular («» = ninguno). «p»: mandar una prueba para ver si llega
        if (typeof m.tok !== "string" || (m.tok && !PUSH_RE.test(m.tok))) return;
        if (!m.tok) return this.st.delete("push");
        if ((await this.st.get("push")) !== m.tok) await this.st.put("push", m.tok);
        if (typeof m.p === "string" && PEDIDO_RE.test(m.p)) await this.despertar({ p: m.p });
        return;
      }
      case "ok":
        if (typeof m.n === "string" && /^[0-9a-z-]{1,80}$/i.test(m.n)) await this.st.delete("a:" + m.n);
        return;
    }
  }

  /** La lista completa de teles de Mochi TV: la que no viene se olvida y se corta al tiro. */
  async registrar(lista) {
    if (!Array.isArray(lista) || lista.length > MAX_TELES) return;
    const nuevas = {};
    for (const x of lista) {
      if (!objeto(x) || typeof x.id !== "string" || !ID_RE.test(x.id) || x.id === "mama" || typeof x.pub !== "string" || !PUB_RE.test(x.pub)) return;
      nuevas[x.id] = x.pub;
    }
    const antes = await this.teles();
    await this.st.put("teles", nuevas);
    for (const id of Object.keys(antes)) if (nuevas[id] !== antes[id]) {
      for (const ws of this.ctx.getWebSockets("tele:" + id)) { try { ws.close(4403, "no registrada"); } catch {} }
      await this.borrar(["lista:" + id, "muestra:" + id, "visto:" + id]);
      await this.borrar((await this.pendientes()).filter(([, a]) => a.de === id).map(([k]) => k));
      await this.contarMuestra(id, {});
    }
    await this.avisarEstado();
  }

  async deTele(id, m) {
    const mama = this.mama();
    if (m.t === "res") {
      if (mama && typeof m.id === "string" && PEDIDO_RE.test(m.id) && typeof m.m === "string")
        this.mandar(mama, { t: "res", de: id, id: m.id, m: m.m, ...(typeof m.b === "string" ? { b: m.b } : {}) });
      return;
    }
    if (m.t !== "aviso" || typeof m.m !== "string" || m.m.length > MAX_AVISO) return;
    const p = m.p === undefined ? null : muestraLimpia(m.p);
    if (p) {
      if (p.ch) await this.st.put("muestra:" + id, { p, at: Date.now() }); else await this.st.delete("muestra:" + id);
      await this.contarMuestra(id, p);
    }
    // «u»: solo interesa el último de su clase (el pulso); los demás se guardan en orden. No se borra hasta que el celular diga que lo tiene.
    const n = m.u === true ? "0u-" + id : String(Date.now()).padStart(14, "0") + "-" + crypto.randomUUID().slice(0, 8);
    await this.st.put("a:" + n, { de: id, m: m.m, at: Date.now() });
    const todos = await this.pendientes();
    if (todos.length > MAX_AVISOS) await this.borrar(todos.slice(0, todos.length - MAX_AVISOS).map(([k]) => k));
    if (mama) this.mandar(mama, { t: "aviso", n, de: id, m: m.m });
    // proto 25: la tele lo guarda hasta saber que quedó aquí (una conexión muerta puede tardar un minuto en notarse)
    const ws = typeof m.i === "string" && AVISO_RE.test(m.i) && this.socket("tele:" + id);
    if (ws) this.mandar(ws, { t: "ok", i: m.i });
    // el pulso y «qué muestro» (los que traen «p») no se muestran: no vale la pena despertar al celular por ellos
    const señal = await this.senales(id);
    if (señal || (m.u !== true && m.p === undefined)) await this.despertar();
  }

  /** ¿Alguna tele dejó de dar señales mientras esta habla, o volvió esta? Lo que se avisa lo decide Mochi TV. */
  async senales(id) {
    const ahora = Date.now(), antes = await this.st.get("visto:" + id);
    let cambio = !!antes?.muda;
    await this.st.put("visto:" + id, { at: ahora });
    for (const otra of Object.keys(await this.teles())) if (otra !== id) {
      const v = await this.st.get("visto:" + otra);
      if (v && !v.muda && ahora - v.at > MUDA_MS) { await this.st.put("visto:" + otra, { ...v, muda: true }); cambio = true; }
    }
    return cambio;
  }

  /** Le pide a Google que despierte a Mochi TV. Se pide aunque parezca conectada: una conexión puede llevar minutos muerta. */
  async despertar(datos = {}, intento = 1) {
    const tok = this.push && await this.st.get("push");
    if (!tok) return;
    const ahora = Date.now();
    if (!datos.p && intento === 1 && ahora - this.ultimoPush < PUSH_JUNTOS_MS) return;
    this.ultimoPush = ahora;
    try {
      const r = await this.push(tok, { t: "casa", ...datos });
      if (r === "fuera" && (await this.st.get("push")) === tok) await this.st.delete("push");
    } catch (e) {
      console.log("despertar: " + (e?.message || e));
      this.ultimoPush = 0;
      if (datos.p || intento >= PUSH_INTENTOS) return;   // una prueba que no llega ya dice lo que tenía que decir
      await this.st.put("despertar", intento + 1);
      await this.st.setAlarm(ahora + 60_000);
    }
  }

  /** A las demás teles solo les llega qué muestra esta. */
  async contarMuestra(id, p) {
    for (const otra of Object.keys(await this.teles())) if (otra !== id) {
      const ws = this.socket("tele:" + otra);
      if (ws) this.mandar(ws, { t: "muestra", de: id, p });
    }
  }

  async alarma() {
    const intento = await this.st.get("despertar");
    if (intento) await this.st.delete("despertar");
    const ahora = Date.now();
    const nonces = [...await this.st.list({ prefix: "nonce:" })];
    await this.borrar(nonces.filter(([, v]) => v < ahora).map(([k]) => k));
    const quedan = (await this.pendientes()).length;
    if (quedan || this.ctx.getWebSockets().length || nonces.some(([, v]) => v >= ahora)) await this.st.setAlarm(ahora + 3600_000);
    if (intento && quedan) await this.despertar({}, intento);   // al final: si vuelve a fallar, deja la alarma más cerca
  }
}
