// Pruebas de la revisión de teles del Puente directo (node --test, sin Cloudflare).
import { test } from "node:test";
import assert from "node:assert/strict";
import { nuevoNonce, nonceValido, revisarTele, b64uEnc, ETIQUETA } from "../src/tele-auth.js";

const HOST = "mochi-puente.ejemplo.workers.dev";
const NK = "clave-de-nonce-de-prueba-larga";
const enc = new TextEncoder();
const par = () => crypto.subtle.generateKey({ name: "ECDSA", namedCurve: "P-256" }, true, ["sign", "verify"]);
const spki = async (k) => b64uEnc(new Uint8Array(await crypto.subtle.exportKey("spki", k.publicKey)));
const firmar = async (k, texto) => b64uEnc(new Uint8Array(await crypto.subtle.sign({ name: "ECDSA", hash: "SHA-256" }, k.privateKey, enc.encode(texto))));

async function escenario(cambios = {}) {
  const mama = cambios.mama || await par();
  const telK = await par();
  const ahora = Math.floor(Date.now() / 1000);
  const boleto = { v: 1, n: 5, tele: "tcl", nombre: "TCL", pub: await spki(telK), defecto: true,
    apps_ok: ["tv.twitch.android.app", "tv.pluto.android"], host: HOST, desde: ahora - 60, hasta: ahora + 48 * 3600, ...cambios.boleto };
  const b64 = b64uEnc(enc.encode(JSON.stringify(boleto)));
  const nonce = cambios.nonce || await nuevoNonce(NK);
  const h = new Headers({
    "x-mochi-boleto": b64,
    "x-mochi-firma-mama": await firmar(cambios.firmaMamaCon || mama, b64),
    "x-mochi-nonce": nonce,
    "x-mochi-firma-tele": await firmar(cambios.firmaTeleCon || telK, nonce + "|" + (cambios.teleFirmada || boleto.tele) + "|" + HOST + "|" + ETIQUETA),
  });
  return { h, opts: { mamaPub: await spki(cambios.mamaPubDe || mama), nonceKey: NK, host: HOST, nMin: cambios.nMin || 0 } };
}

test("boleto bueno entra", async () => {
  const { h, opts } = await escenario();
  const r = await revisarTele(h, opts);
  assert.equal(r.ok, true, r.motivo);
  assert.equal(r.tele.id, "tcl");
  assert.equal(r.tele.defecto, true);
  assert.deepEqual(r.tele.apps_ok, ["tv.twitch.android.app", "tv.pluto.android"]);
});

const malos = {
  "firmado por otra Mamá": async () => { const otra = await par(); return escenario({ firmaMamaCon: otra }); },
  "MAMA_PUB de otra": async () => { const otra = await par(); return escenario({ mamaPubDe: otra }); },
  "firma de tele falsa": async () => { const otra = await par(); return escenario({ firmaTeleCon: otra }); },
  "firma de tele para otra tele": () => escenario({ teleFirmada: "otra" }),
  "vencido": () => escenario({ boleto: { desde: 1000, hasta: 2000 } }),
  "dura demasiado": () => escenario({ boleto: { hasta: Math.floor(Date.now() / 1000) + 30 * 86400 } }),
  "otro host": () => escenario({ boleto: { host: "malo.workers.dev" } }),
  "n bajo n_min": () => escenario({ nMin: 9 }),
  "id con caracteres raros": () => escenario({ boleto: { tele: "TCL/../x" } }),
  "versión distinta": () => escenario({ boleto: { v: 2 } }),
  "apps_ok con basura": () => escenario({ boleto: { apps_ok: ["sh -c x"] } }),
  "nonce inventado": () => escenario({ nonce: "abc.123.def" }),
};
for (const [nombre, armar] of Object.entries(malos)) {
  test("rechaza: " + nombre, async () => {
    const { h, opts } = await armar();
    const r = await revisarTele(h, opts);
    assert.equal(r.ok, false, nombre);
  });
}

test("rechaza boleto alterado después de firmar", async () => {
  const { h, opts } = await escenario();
  const b = JSON.parse(Buffer.from(h.get("x-mochi-boleto"), "base64url").toString());
  b.apps_ok.push("com.android.vending");
  h.set("x-mochi-boleto", b64uEnc(enc.encode(JSON.stringify(b))));
  assert.equal((await revisarTele(h, opts)).ok, false);
});

test("nonce viejo no vale", async () => {
  const n = await nuevoNonce(NK, Math.floor(Date.now() / 1000) - 120);
  assert.equal(await nonceValido(NK, n), null);
  assert.notEqual(await nonceValido(NK, await nuevoNonce(NK)), null);
  assert.equal(await nonceValido("otra-clave", await nuevoNonce(NK)), null);
});

test("sin configurar no deja entrar a nadie", async () => {
  const { h, opts } = await escenario();
  assert.equal((await revisarTele(h, { ...opts, mamaPub: "" })).ok, false);
});

test("nombre con emojis y largo raro entra limpio", async () => {
  const { h, opts } = await escenario({ boleto: { nombre: "Tele 📺 — living <b>" + "x".repeat(80) } });
  const r = await revisarTele(h, opts);
  assert.equal(r.ok, true, r.motivo);
  assert.ok(r.tele.nombre.length <= 40 && !r.tele.nombre.includes("<"));
});

test("rechaza demasiadas apps (no cabrían en el DO)", async () => {
  const apps = Array.from({ length: 21 }, (_, i) => "com.app.n" + i);
  const { h, opts } = await escenario({ boleto: { apps_ok: apps } });
  assert.equal((await revisarTele(h, opts)).ok, false);
});

test("rechaza nonce vencido aunque todo lo demás esté bien", async () => {
  const viejo = await nuevoNonce(NK, Math.floor(Date.now() / 1000) - 90);
  const { h, opts } = await escenario({ nonce: viejo });
  assert.equal((await revisarTele(h, opts)).ok, false);
});

test("rechaza firma de largo distinto de 64 bytes (DER sin convertir)", async () => {
  const { h, opts } = await escenario();
  h.set("x-mochi-firma-tele", b64uEnc(new Uint8Array(70)));
  assert.equal((await revisarTele(h, opts)).ok, false);
});

test("rechaza pub inválida", async () => {
  const { h, opts } = await escenario({ boleto: { pub: "AAAA" } });
  assert.equal((await revisarTele(h, opts)).ok, false);
});
