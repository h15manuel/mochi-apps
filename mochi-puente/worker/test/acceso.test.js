// Acceso seguro (1.7): OAuth con aprobación en el celular e interruptores por IA, sin red ni Cloudflare.
import { test } from "node:test";
import assert from "node:assert/strict";
import * as a from "../src/acceso.js";

// imita la API de storage del Durable Object (get/put/delete/list) con un Map
function almacen() {
  const m = new Map();
  const copia = (v) => (v === undefined ? undefined : structuredClone(v));
  return {
    m,
    async get(k) { if (Array.isArray(k)) return new Map(k.filter((x) => m.has(x)).map((x) => [x, copia(m.get(x))])); return copia(m.get(k)); },
    async put(k, v) { if (typeof k === "object") for (const [x, y] of Object.entries(k)) m.set(x, copia(y)); else m.set(k, copia(v)); },
    async delete(k) { for (const x of Array.isArray(k) ? k : [k]) m.delete(x); },
    async list({ prefix }) { return new Map([...m].filter(([k]) => k.startsWith(prefix)).sort().map(([k, v]) => [k, copia(v)])); },
  };
}

const VERIF = "verificador-largo-de-prueba-0123456789-abcdefghij";
async function conectar(store, { uri = "https://chatgpt.com/connector_platform_oauth_redirect", nombre = "ChatGPT", aprobar = true } = {}) {
  const cli = await a.registrar(store, { client_name: nombre, redirect_uris: [uri] });
  const sol = await a.nuevaSolicitud(store, { client_id: cli.client_id, redirect_uri: uri, response_type: "code",
    code_challenge: await a.s256(VERIF), code_challenge_method: "S256", state: "xyz", navegador: "nav1" });
  assert.equal((await a.estadoSolicitud(store, sol.id, "nav1")).estado, "esperando");
  assert.ok(await a.decidir(store, sol.id, aprobar));
  const est = await a.estadoSolicitud(store, sol.id, "nav1");
  const ir = new URL(est.ir);
  return { cli, sol, est, ir };
}

test("flujo completo: registrar, aprobar en el celular, canjear con PKCE y usar el token", async () => {
  const store = almacen();
  await a.abrirVentana(store);
  const { cli, est, ir } = await conectar(store);
  assert.equal(est.estado, "aprobada");
  assert.equal(ir.searchParams.get("state"), "xyz");
  const t = await a.token(store, { grant_type: "authorization_code", client_id: cli.client_id, code: ir.searchParams.get("code"),
    code_verifier: VERIF, redirect_uri: cli.redirect_uris[0] });
  assert.match(t.access_token, /^mpa_/);
  const q = await a.revisarToken(store, t.access_token);
  assert.deepEqual([q.prov, q.activo, q.teles], ["chatgpt", true, true]);
  // el código es de un solo uso
  await assert.rejects(a.token(store, { grant_type: "authorization_code", client_id: cli.client_id, code: ir.searchParams.get("code"), code_verifier: VERIF }));
  // renovar entrega tokens nuevos
  const t2 = await a.token(store, { grant_type: "refresh_token", client_id: cli.client_id, refresh_token: t.refresh_token });
  assert.ok(await a.revisarToken(store, t2.access_token));
  // la renovación no cambia (Gemini lo exige) y sigue sirviendo
  assert.equal(t2.refresh_token, t.refresh_token);
  const t3 = await a.token(store, { grant_type: "refresh_token", client_id: cli.client_id, refresh_token: t.refresh_token });
  assert.ok(await a.revisarToken(store, t3.access_token));
  // en la base no quedan tokens en claro
  assert.ok(![...store.m.keys()].some((k) => k.includes(t.access_token) || k.includes(t.refresh_token)));
});

test("sin aprobar en el celular no hay token; rechazar devuelve access_denied", async () => {
  const store = almacen();
  await a.abrirVentana(store);
  const { cli, est, ir } = await conectar(store, { aprobar: false });
  assert.equal(est.estado, "rechazada");
  assert.equal(ir.searchParams.get("error"), "access_denied");
  await assert.rejects(a.token(store, { grant_type: "authorization_code", client_id: cli.client_id, code: "inventado", code_verifier: VERIF }), /Cliente desconocido/);
  assert.equal(await a.revisarToken(store, "mpa_inventado"), null);
});

test("PKCE equivocado, otro navegador o redirect ajeno no sirven", async () => {
  const store = almacen();
  await a.abrirVentana(store);
  const cli = await a.registrar(store, { client_name: "Claude", redirect_uris: ["https://claude.ai/api/mcp/auth_callback"] });
  await assert.rejects(a.nuevaSolicitud(store, { client_id: cli.client_id, redirect_uri: "https://malo.example/cb", response_type: "code",
    code_challenge: await a.s256(VERIF), code_challenge_method: "S256" }), /no corresponde/);
  await assert.rejects(a.nuevaSolicitud(store, { client_id: cli.client_id, redirect_uri: cli.redirect_uris[0], response_type: "code",
    code_challenge: "x", code_challenge_method: "plain" }), (e) => e.redirigir === true);
  const sol = await a.nuevaSolicitud(store, { client_id: cli.client_id, redirect_uri: cli.redirect_uris[0], response_type: "code",
    code_challenge: await a.s256(VERIF), code_challenge_method: "S256", navegador: "nav1" });
  await a.decidir(store, sol.id, true);
  assert.equal((await a.estadoSolicitud(store, sol.id, "otro-navegador")).estado, "vencida");
  const code = new URL((await a.estadoSolicitud(store, sol.id, "nav1")).ir).searchParams.get("code");
  await assert.rejects(a.token(store, { grant_type: "authorization_code", client_id: cli.client_id, code, code_verifier: "otro-verificador-que-no-calza-0123456789abcdef" }), /PKCE/);
});

test("el proveedor sale de la dirección de vuelta, no del nombre", () => {
  assert.equal(a.proveedorDe(["https://claude.ai/api/mcp/auth_callback"], "x"), "claude");
  assert.equal(a.proveedorDe(["https://chatgpt.com/connector_platform_oauth_redirect"], "x"), "chatgpt");
  assert.equal(a.proveedorDe(["https://gemini.google.com/cb"], "x"), "gemini");
  assert.equal(a.proveedorDe(["https://malo.example/cb"], "Claude"), "otro");
  // 1.8.2: mezclar una dirección de Claude con otra ajena ya no se presenta como Claude
  assert.equal(a.proveedorDe(["https://claude.ai/api/mcp/auth_callback", "https://atacante.example/cb"], "Claude"), "otro");
  assert.equal(a.proveedorDe(["https://evil.claude.ai.atacante.example/cb"], "x"), "otro");
  assert.equal(a.proveedorDe(["https://sites.google.com/x"], "Gemini"), "otro");
  assert.equal(a.proveedorDe(["http://localhost:33418/callback"], "Claude Code"), "claude");
  assert.ok(a.mismoRedirect("http://localhost:1/cb", "http://localhost:5555/cb"));
  assert.ok(!a.mismoRedirect("https://claude.ai/a", "https://claude.ai/b"));
  // Gemini cambia su dirección atada al usuario entre intentos: se acepta solo esa forma exacta
  const g = "https://oauth-redirect.googleusercontent.com/r/user_bound_custom-mcp-e6e321db30e2ec54c0b91db2";
  assert.ok(a.mismoRedirect(g, "https://oauth-redirect.googleusercontent.com/r/user_bound_custom-mcp-09b377733c2e0f0277571408"));
  assert.ok(!a.mismoRedirect(g, "https://oauth-redirect.googleusercontent.com/r/otra-cosa"));
  assert.ok(!a.mismoRedirect(g, "https://malo.example/r/user_bound_custom-mcp-123"));
  assert.ok(!a.mismoRedirect("https://claude.ai/cb", "https://oauth-redirect.googleusercontent.com/r/user_bound_custom-mcp-1"));
  assert.equal(a.proveedorDe([g], "x"), "gemini");
});

test("interruptores: apagar la IA o sus teles se refleja al tiro, aunque el token siga vigente", async () => {
  const store = almacen();
  await a.abrirVentana(store);
  const { cli, ir } = await conectar(store);
  const t = await a.token(store, { grant_type: "authorization_code", client_id: cli.client_id, code: ir.searchParams.get("code"), code_verifier: VERIF });
  await a.accionIa(store, "teles_no", "chatgpt");
  assert.deepEqual(await a.revisarToken(store, t.access_token).then((q) => [q.activo, q.teles]), [true, false]);
  await a.accionIa(store, "apagar", "chatgpt");
  assert.equal((await a.revisarToken(store, t.access_token)).activo, false);
  // Claude no se ve afectado y empieza apagado hasta que se aprueba
  assert.deepEqual(await a.permisosDe(store, "claude"), { activo: false, teles: true });
  // el enlace antiguo ya no existe: no es una IA que se pueda encender
  assert.equal(await a.accionIa(store, "activar", "enlace"), false);
  // quitar borra las conexiones: el token deja de existir
  await a.accionIa(store, "quitar", "chatgpt");
  assert.equal(await a.revisarToken(store, t.access_token), null);
  assert.equal(await a.accionIa(store, "activar", "__proto__"), false);
});

test("estadoIas: lo que ve el celular", async () => {
  const store = almacen();
  await a.abrirVentana(store);
  await conectar(store);
  await a.abrirVentana(store);   // aprobar cerró la ventana: para una segunda IA se vuelve a abrir
  const cli = await a.registrar(store, { client_name: "Claude", redirect_uris: ["https://claude.ai/api/mcp/auth_callback"] });
  await a.nuevaSolicitud(store, { client_id: cli.client_id, redirect_uri: cli.redirect_uris[0], response_type: "code",
    code_challenge: await a.s256(VERIF), code_challenge_method: "S256", navegador: "n" });
  const e = await a.estadoIas(store);
  assert.deepEqual(e.proveedores.map((p) => p.id), ["claude", "chatgpt", "gemini"]);
  assert.equal(e.proveedores.find((p) => p.id === "chatgpt").conexiones.length, 1);
  assert.equal(e.pendientes.length, 1);
  assert.equal(e.pendientes[0].ia, "Claude");
  assert.match(e.pendientes[0].codigo, /^\d{6}$/);
});

test("1.8.2: sin la ventana abierta desde el celular no se registra ni se conecta ninguna IA", async () => {
  const store = almacen();
  await assert.rejects(a.registrar(store, { client_name: "Claude", redirect_uris: ["https://claude.ai/api/mcp/auth_callback"] }), /Conectar una IA/);
  await a.abrirVentana(store);
  const cli = await a.registrar(store, { client_name: "Claude", redirect_uris: ["https://claude.ai/api/mcp/auth_callback"] });
  await a.abrirVentana(store, 0);   // se cerró
  await assert.rejects(a.nuevaSolicitud(store, { client_id: cli.client_id, redirect_uri: cli.redirect_uris[0], response_type: "code",
    code_challenge: await a.s256(VERIF), code_challenge_method: "S256" }), /Conectar una IA/);
  // la ventana vence sola a los 10 min
  await a.abrirVentana(store);
  assert.equal(await a.ventanaAbierta(store, Date.now() + 11 * 60_000), false);
});

test("1.8.2: aprobar una IA cierra la ventana", async () => {
  const store = almacen();
  await a.abrirVentana(store);
  await conectar(store);
  assert.equal(await a.ventanaAbierta(store), false);
  assert.equal((await a.estadoIas(store)).ventana, 0);
});
