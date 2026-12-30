// Pruebas de Casa, el camino entre Mochi TV y sus teles (node --test, sin Cloudflare).
import { test } from "node:test";
import assert from "node:assert/strict";
import { nuevoNonce, b64uEnc, ETIQUETA as ETIQUETA_IA } from "../src/tele-auth.js";
import { revisar, muestraLimpia, Nucleo, ETIQUETA, MAX_MSG, MAX_AVISOS, MAX_AVISO, GUARDA_MS } from "../src/casa.js";

const HOST = "mochi-puente.ejemplo.workers.dev", NK = "clave-de-nonce-de-prueba-larga";
const enc = new TextEncoder();
const par = () => crypto.subtle.generateKey({ name: "ECDSA", namedCurve: "P-256" }, true, ["sign", "verify"]);
const spki = async (k) => b64uEnc(new Uint8Array(await crypto.subtle.exportKey("spki", k.publicKey)));
const firmar = async (k, t) => b64uEnc(new Uint8Array(await crypto.subtle.sign({ name: "ECDSA", hash: "SHA-256" }, k.privateKey, enc.encode(t))));
const mamaK = await par(), teleK = await par(), otraK = await par(), malaK = await par();
const P = { mama: await spki(mamaK), tele: await spki(teleK), otra: await spki(otraK), mala: await spki(malaK) };

async function pase(rol, id, k, c = {}) {
  const nonce = c.nonce || await nuevoNonce(NK, c.hora);
  const h = new Headers({ "x-mochi-rol": rol, "x-mochi-id": id, "x-mochi-nonce": nonce,
    "x-mochi-firma": await firmar(k, [nonce, c.rolFirmado || rol, c.idFirmado || id, c.host || HOST, c.etiqueta || ETIQUETA].join("|")) });
  if (rol === "tele") h.set("x-mochi-pub", c.pub || await spki(k));
  return revisar(h, { mamaPub: P.mama, nonceKey: NK, host: HOST });
}

// ── un Durable Object de mentira ──
class WS {
  constructor() { this.readyState = 1; this.llegan = []; this.at = null; }
  send(s) { if (this.readyState !== 1) throw new Error("cerrado"); this.llegan.push(JSON.parse(s)); }
  close(c) { this.readyState = 3; this.codigo = c; }
  serializeAttachment(a) { this.at = structuredClone(a); }
  deserializeAttachment() { return this.at; }
  de(t) { return this.llegan.filter((m) => m.t === t); }
}
function casa(push = null) {
  const datos = new Map(), sockets = [];
  let alarma = null;
  const ctx = {
    storage: {
      get: async (k) => structuredClone(datos.get(k)), put: async (k, v) => { datos.set(k, structuredClone(v)); },
      delete: async (k) => { for (const x of [k].flat()) datos.delete(x); },
      list: async ({ prefix }) => new Map([...datos].filter(([k]) => k.startsWith(prefix)).sort(([a], [b]) => a < b ? -1 : 1)),
      getAlarm: async () => alarma, setAlarm: async (t) => { alarma = t; },
    },
    getWebSockets: (tag) => sockets.filter((s) => (!tag || s.tag === tag) && s.ws.readyState === 1).map((s) => s.ws),
    getWebSocketAutoResponseTimestamp: () => null,
  };
  const n = new Nucleo(ctx, push);
  const entra = async (rol, id, pub) => {
    const q = { rol, id, pub, nonce: crypto.randomUUID() };
    if (!(await n.admitir(q))) return null;
    const ws = new WS();
    sockets.push({ ws, tag: rol === "mama" ? "mama" : "tele:" + id });
    await n.entrar(ws, q);
    return ws;
  };
  const di = (ws, m) => n.mensaje(ws, typeof m === "string" ? m : JSON.stringify(m));
  return { n, datos, entra, di, alarma: () => alarma };
}
async function lista(push) {
  const c = casa(push);
  const mama = await c.entra("mama", "mama");
  await c.di(mama, { t: "teles", teles: [{ id: "tele-uno", pub: P.tele }, { id: "tele-dos", pub: P.otra }] });
  return { ...c, mama, uno: await c.entra("tele", "tele-uno", P.tele), dos: await c.entra("tele", "tele-dos", P.otra) };
}

test("entran Mochi TV y una tele con firma buena", async () => {
  assert.equal((await pase("mama", "mama", mamaK)).ok, true);
  const r = await pase("tele", "tele-uno", teleK);
  assert.equal(r.ok, true, r.motivo);
  assert.equal(r.quien.pub, P.tele);
});

const malos = {
  "otra llave diciendo que es Mochi TV": () => pase("mama", "mama", malaK),
  "una tele diciendo que es Mochi TV": () => pase("mama", "mama", teleK),
  "firma de tele con otra llave": () => pase("tele", "tele-uno", malaK, { pub: P.tele }),
  "firmado para otra tele": () => pase("tele", "tele-uno", teleK, { idFirmado: "tele-dos" }),
  "firmado con otro rol": () => pase("tele", "tele-uno", teleK, { rolFirmado: "mama" }),
  "firmado para la ruta de la IA": () => pase("tele", "tele-uno", teleK, { etiqueta: ETIQUETA_IA }),
  "firmado para otro conector": () => pase("mama", "mama", mamaK, { host: "malo.workers.dev" }),
  "nonce inventado": () => pase("mama", "mama", mamaK, { nonce: "abc.123.def" }),
  "nonce viejo": () => pase("mama", "mama", mamaK, { hora: Math.floor(Date.now() / 1000) - 120 }),
  "id raro": () => pase("tele", "../x", teleK),
  "tele llamada mama": () => pase("tele", "mama", teleK),
  "rol desconocido": () => pase("jefe", "mama", mamaK),
};
for (const [nombre, armar] of Object.entries(malos)) test("no entra: " + nombre, async () => assert.equal((await armar()).ok, false));

test("el mismo nonce no sirve dos veces", async () => {
  const c = casa(), q = { rol: "mama", id: "mama", nonce: "x" };
  assert.equal(await c.n.admitir(q), true);
  assert.equal(await c.n.admitir(q), false);
});

test("una tele sin registrar, o con otra llave, no entra", async () => {
  const c = casa();
  assert.equal(await c.entra("tele", "tele-uno", P.tele), null);
  const mama = await c.entra("mama", "mama");
  await c.di(mama, { t: "teles", teles: [{ id: "tele-uno", pub: P.tele }] });
  assert.equal(await c.entra("tele", "tele-uno", P.mala), null);
  assert.ok(await c.entra("tele", "tele-uno", P.tele));
});

test("orden y respuesta van y vuelven, solo a esa tele", async () => {
  const c = await lista();
  await c.di(c.mama, { t: "orden", to: "tele-uno", id: "aabbccdd", m: "sobre", b: "trozo" });
  assert.deepEqual(c.uno.de("orden"), [{ t: "orden", id: "aabbccdd", m: "sobre", b: "trozo" }]);
  assert.equal(c.dos.de("orden").length, 0);
  await c.di(c.uno, { t: "res", id: "aabbccdd", m: "respuesta" });
  assert.deepEqual(c.mama.de("res"), [{ t: "res", de: "tele-uno", id: "aabbccdd", m: "respuesta" }]);
});

test("si la tele no está, se dice al tiro y la orden no queda guardada", async () => {
  const c = await lista();
  c.uno.close();
  await c.di(c.mama, { t: "orden", to: "tele-uno", id: "aabbccdd", m: "sobre" });
  assert.deepEqual(c.mama.de("no"), [{ t: "no", id: "aabbccdd" }]);
  assert.equal((await c.entra("tele", "tele-uno", P.tele)).de("orden").length, 0);
});

test("una tele no puede mandar órdenes, registrar teles ni cambiar listas", async () => {
  const c = await lista();
  await c.di(c.uno, { t: "orden", to: "tele-dos", id: "aabbccdd", m: "sobre" });
  await c.di(c.uno, { t: "teles", teles: [] });
  await c.di(c.uno, { t: "lista", to: "tele-dos", m: "x" });
  assert.equal(c.dos.de("orden").length + c.dos.de("lista").length, 0);
  assert.equal(c.dos.readyState, 1);
  assert.equal(Object.keys(c.datos.get("teles")).length, 2);
});

test("una tele quitada se corta al tiro, no vuelve y se olvida lo suyo", async () => {
  const c = await lista();
  await c.di(c.uno, { t: "aviso", m: "sobre", p: { pf: "twitch", ch: "canal", since: 5 } });
  await c.di(c.mama, { t: "teles", teles: [{ id: "tele-dos", pub: P.otra }] });
  assert.equal(c.uno.codigo, 4403);
  assert.equal(await c.entra("tele", "tele-uno", P.tele), null);
  assert.equal([...c.datos.keys()].filter((k) => k.startsWith("a:") || k.includes("tele-uno")).length, 0);
  assert.deepEqual(c.dos.de("muestra").pop(), { t: "muestra", de: "tele-uno", p: {} });
});

test("celular dormido (sin ping): el aviso igual se le manda, y queda guardado", async () => {
  const c = await lista();
  c.mama.at.desde = 0;
  await c.di(c.uno, { t: "aviso", m: "sobre" });
  assert.equal(c.mama.de("aviso").length, 1);
  assert.equal((await c.n.pendientes()).length, 1);
});

test("una tele quitada con el socket todavía abierto tampoco habla", async () => {
  const c = await lista();
  c.datos.set("teles", { "tele-dos": P.otra });
  await c.di(c.uno, { t: "aviso", m: "sobre" });
  assert.equal(c.mama.de("aviso").length, 0);
  assert.equal(c.uno.codigo, 4403);
});

test("un registro con basura no cambia nada", async () => {
  const c = await lista();
  for (const teles of [null, {}, [{ id: "x" }], [{ id: "tele-uno", pub: "corta" }], [{ id: "mama", pub: P.tele }], Array(11).fill({ id: "tele-uno", pub: P.tele })])
    await c.di(c.mama, { t: "teles", teles });
  assert.equal(Object.keys(c.datos.get("teles")).length, 2);
});

test("los avisos esperan al celular y se borran cuando dice que los tiene", async () => {
  const c = await lista();
  c.mama.close();
  for (let i = 0; i < 3; i++) { await c.di(c.uno, { t: "aviso", m: "a" + i }); await new Promise((r) => setTimeout(r, 2)); }
  const mama = await c.entra("mama", "mama");
  assert.deepEqual(mama.de("aviso").map((a) => a.m), ["a0", "a1", "a2"]);
  for (const a of mama.de("aviso")) await c.di(mama, { t: "ok", n: a.n });
  mama.close();
  assert.equal((await c.entra("mama", "mama")).de("aviso").length, 0);
});

test("la tele sabe que su aviso quedó guardado, esté o no el celular", async () => {
  const c = await lista();
  await c.di(c.uno, { t: "aviso", m: "a", i: "ab12" });
  c.mama.close();
  await c.di(c.uno, { t: "aviso", m: "b", i: "ff00" });
  assert.deepEqual(c.uno.de("ok"), [{ t: "ok", i: "ab12" }, { t: "ok", i: "ff00" }]);
  assert.equal(c.dos.de("ok").length, 0);
  await c.di(c.uno, { t: "aviso", m: "c" });                                   // tele de antes: sin id, sin respuesta
  await c.di(c.uno, { t: "aviso", m: "d", i: "<b>" });
  await c.di(c.uno, { t: "aviso", m: "x".repeat(MAX_AVISO + 1), i: "0a" });    // no se guardó: no se confirma
  assert.equal(c.uno.de("ok").length, 2);
});

test("del pulso solo queda el último", async () => {
  const c = await lista();
  c.mama.close();
  for (let i = 0; i < 5; i++) await c.di(c.uno, { t: "aviso", m: "p" + i, u: true });
  assert.deepEqual((await c.entra("mama", "mama")).de("aviso").map((a) => a.m), ["p4"]);
});

test("tope de avisos guardados, y a las 24 h se botan", async () => {
  const c = await lista();
  c.mama.close();
  for (let i = 0; i < MAX_AVISOS + 15; i++) await c.di(c.uno, { t: "aviso", m: "a" + i });
  assert.equal((await c.n.pendientes()).length, MAX_AVISOS);
  for (const [k, v] of c.datos) if (k.startsWith("a:")) v.at -= GUARDA_MS + 1;
  assert.equal((await c.entra("mama", "mama")).de("aviso").length, 0);
});

test("mensaje gigante corta; aviso gigante se ignora; basura no bota nada", async () => {
  const c = await lista();
  await c.di(c.uno, { t: "aviso", m: "x".repeat(MAX_AVISO + 1) });
  assert.equal(c.mama.de("aviso").length, 0);
  for (const s of ["{", "null", "[]", "7", '{"t":"aviso"}', '{"t":"res","id":"../x","m":"a"}']) await c.di(c.dos, s);
  assert.equal(c.dos.readyState, 1);
  await c.di(c.uno, "x".repeat(MAX_MSG + 1));
  assert.equal(c.uno.codigo, 1009);
});

test("reparto: a la otra tele solo le llega qué se muestra, limpio", async () => {
  const c = await lista();
  await c.di(c.uno, { t: "aviso", m: "sobre", p: { pf: "twitch", ch: "Canal_1", since: 9, manual: true, cmd: "open", name: "<b>" } });
  assert.deepEqual(c.dos.de("muestra"), [{ t: "muestra", de: "tele-uno", p: { pf: "twitch", ch: "canal_1", since: 9, manual: true } }]);
  assert.equal(c.dos.de("aviso").length, 0);
  c.dos.close();
  assert.equal((await c.entra("tele", "tele-dos", P.otra)).de("muestra").length, 1);   // al volver se entera
  for (const [k, v] of c.datos) if (k.startsWith("muestra:")) v.at -= 26 * 60_000;
  assert.equal((await c.entra("tele", "tele-dos", P.otra)).de("muestra").length, 0);   // uno viejo ya no vale
  assert.equal(muestraLimpia({ pf: "otra", ch: "abc" }), null);
  assert.equal(muestraLimpia({ pf: "kick", ch: "a;rm" }), null);
  assert.deepEqual(muestraLimpia({ ch: "" }), {});
});

test("la lista de canales queda para la tele que estaba apagada", async () => {
  const c = await lista();
  c.dos.close();
  await c.di(c.mama, { t: "lista", to: "tele-dos", m: "sobre-lista" });
  assert.deepEqual((await c.entra("tele", "tele-dos", P.otra)).de("lista"), [{ t: "lista", m: "sobre-lista" }]);
  assert.equal(c.uno.de("lista").length, 0);
});

test("un solo celular a la vez, y sabe qué teles están", async () => {
  const c = await lista();
  const nuevo = await c.entra("mama", "mama");
  assert.equal(c.mama.codigo, 4000);
  assert.deepEqual(nuevo.de("estado").pop().teles, [{ id: "tele-uno", on: true }, { id: "tele-dos", on: true }]);
});

test("la limpieza bota los nonces vencidos", async () => {
  const c = await lista();
  for (const [k] of c.datos) if (k.startsWith("nonce:")) c.datos.set(k, 1);
  await c.n.alarma();
  assert.equal([...c.datos.keys()].filter((k) => k.startsWith("nonce:")).length, 0);
});

// ── 1.16: despertar al celular con Firebase ──
const TOK = "token-de-prueba:APA91b_largo-largo-largo";
function google(falla = () => null) {
  const van = [];
  return { van, push: async (tok, d) => { van.push({ tok, d }); const f = falla(van.length); if (f instanceof Error) throw f; return f || "ok"; } };
}
async function conPush(falla) {
  const g = google(falla), c = await lista(g.push);
  await c.di(c.mama, { t: "push", tok: TOK });
  return { ...c, g, van: g.van };
}
const calla = async (f) => { const l = console.log; console.log = () => {}; try { return await f(); } finally { console.log = l; } };

test("un aviso despierta al celular, sin contarle nada a Google", async () => {
  const c = await conPush();
  c.mama.close();
  await c.di(c.uno, { t: "aviso", m: "sobre-secreto", i: "a1" });
  assert.deepEqual(c.van, [{ tok: TOK, d: { t: "casa" } }]);
  assert.equal(c.uno.de("ok").length, 1);
});

test("también se pide aunque el celular parezca conectado; varios seguidos son uno solo", async () => {
  const c = await conPush();
  for (let i = 0; i < 4; i++) await c.di(c.uno, { t: "aviso", m: "x" + i });
  assert.equal(c.van.length, 1);
  assert.equal(c.mama.de("aviso").length, 4);
});

test("el pulso y lo que muestra una tele no despiertan a nadie", async () => {
  const c = await conPush();
  await c.di(c.uno, { t: "aviso", m: "pulso", u: true, p: {} });
  await c.di(c.uno, { t: "aviso", m: "muestra", p: { pf: "twitch", ch: "canal", since: 1, manual: false } });
  assert.equal(c.van.length, 0);
});

test("una tele que se calla despierta al celular una vez, y otra cuando vuelve", async () => {
  const c = await conPush(), pulso = (ws) => { c.n.ultimoPush = 0; return c.di(ws, { t: "aviso", m: "pulso", u: true }); };
  await pulso(c.uno); await pulso(c.dos);
  assert.equal(c.van.length, 0);
  c.datos.get("visto:tele-dos").at -= 27 * 60_000;
  await pulso(c.uno); await pulso(c.uno);
  assert.equal(c.van.length, 1);
  await pulso(c.dos); await pulso(c.dos);
  assert.equal(c.van.length, 2);
});

test("al entrar, el celular sabe cuándo ya recibió todo", async () => {
  const c = await conPush();
  c.mama.close();
  await c.di(c.uno, { t: "aviso", m: "uno" });
  const otra = await c.entra("mama", "mama");
  assert.deepEqual(otra.llegan.map((m) => m.t).slice(-2), ["aviso", "fin"]);
});

test("la prueba llega con su número; un token o número raro se ignora", async () => {
  const c = await conPush();
  await c.di(c.mama, { t: "push", tok: TOK, p: "abcdef0123456789" });
  assert.deepEqual(c.van, [{ tok: TOK, d: { t: "casa", p: "abcdef0123456789" } }]);
  await c.di(c.mama, { t: "push", tok: "corto" });
  await c.di(c.mama, { t: "push", tok: TOK, p: "<script>" });
  await c.di(c.mama, { t: "push" });
  assert.equal(c.datos.get("push"), TOK);
  assert.equal(c.van.length, 1);
  await c.di(c.mama, { t: "push", tok: "" });
  assert.equal(c.datos.has("push"), false);
});

test("una tele no puede cambiar a quién se despierta", async () => {
  const c = await conPush();
  await c.di(c.uno, { t: "push", tok: "token-del-atacante-largo-largo", p: "abcdef0123456789" });
  assert.equal(c.datos.get("push"), TOK);
  assert.equal(c.van.length, 0);
});

test("token muerto: se olvida, y el aviso queda guardado", async () => {
  const c = await conPush(() => "fuera");
  c.mama.close();
  await c.di(c.uno, { t: "aviso", m: "x" });
  assert.equal(c.datos.has("push"), false);
  assert.equal([...c.datos.keys()].filter((k) => k.startsWith("a:")).length, 1);
});

test("si Google falla se reintenta al minuto, con tope; con el aviso ya recogido, no", () => calla(async () => {
  const c = await conPush(() => new Error("fcm 503"));
  c.mama.close();
  await c.di(c.uno, { t: "aviso", m: "x" });
  assert.ok(c.alarma() - Date.now() <= 60_000);
  for (let i = 0; i < 10; i++) await c.n.alarma();
  assert.equal(c.van.length, 5);
  const d = await conPush(() => new Error("fcm 503"));
  await d.di(d.uno, { t: "aviso", m: "x" });
  await d.di(d.mama, { t: "ok", n: d.mama.de("aviso")[0].n });
  await d.n.alarma();
  assert.equal(d.van.length, 1);
}));

test("sin Firebase configurado, todo sigue como antes", async () => {
  const c = await lista();
  await c.di(c.mama, { t: "push", tok: TOK, p: "abcdef0123456789" });
  await c.di(c.uno, { t: "aviso", m: "x" });
  assert.equal(c.mama.de("aviso").length, 1);
});
