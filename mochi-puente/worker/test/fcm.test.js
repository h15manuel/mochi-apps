// Pruebas del «despierta» por Firebase (node --test, sin Google).
import { test } from "node:test";
import assert from "node:assert/strict";
import { generateKeyPairSync, createVerify } from "node:crypto";
import { crearPush } from "../src/fcm.js";

const { privateKey, publicKey } = generateKeyPairSync("rsa", { modulusLength: 2048 });
const CUENTA = JSON.stringify({ project_id: "mochi-prueba", client_email: "a@b.iam", private_key: privateKey.export({ type: "pkcs8", format: "pem" }) });
const TOK = "token-de-prueba:APA91b_largo-largo-largo";
const res = (status, j) => new Response(JSON.stringify(j), { status });

function google(respuesta = () => res(200, { name: "x" })) {
  const pedidos = [];
  const pedir = async (url, o) => {
    pedidos.push({ url, ...o });
    return url.includes("oauth2") ? res(200, { access_token: "ACCESO", expires_in: 3600 }) : respuesta(pedidos);
  };
  return { pedidos, push: crearPush(CUENTA, pedir) };
}

test("firma bien, y reusa el acceso", async () => {
  const g = google();
  assert.equal(await g.push(TOK, { t: "casa" }), "ok");
  assert.equal(await g.push(TOK, { t: "casa" }), "ok");
  assert.equal(g.pedidos.filter((p) => p.url.includes("oauth2")).length, 1);
  const [a, b, f] = new URLSearchParams(g.pedidos[0].body).get("assertion").split(".");
  assert.ok(createVerify("RSA-SHA256").update(a + "." + b).verify(publicKey, f, "base64url"));
  assert.equal(JSON.parse(Buffer.from(b, "base64url")).scope, "https://www.googleapis.com/auth/firebase.messaging");
});

test("a Google solo le llega «hay algo», con prioridad alta y sin notificación armada", async () => {
  const g = google();
  await g.push(TOK, { t: "casa" });
  assert.deepEqual(JSON.parse(g.pedidos[1].body), { message: { token: TOK, data: { t: "casa" }, android: { priority: "HIGH", ttl: "86400s", collapse_key: "casa" } } });
});

test("un aviso no reemplaza a una prueba que espera", async () => {
  const g = google();
  await g.push(TOK, { t: "casa", p: "abcdef01" });
  const m = JSON.parse(g.pedidos[1].body).message;
  assert.equal(m.android.collapse_key, "prueba");
  assert.deepEqual(m.data, { t: "casa", p: "abcdef01" });
});

test("token que ya no existe: fuera; otro error: reintentar", async () => {
  const mal = (s, c) => google(() => res(s, { error: { details: c ? [{ errorCode: c }] : [] } })).push(TOK, { t: "casa" });
  assert.equal(await mal(404, "UNREGISTERED"), "fuera");
  assert.equal(await mal(403, "SENDER_ID_MISMATCH"), "fuera");
  await assert.rejects(mal(503), /fcm 503/);
  await assert.rejects(mal(404), /fcm 404/);
});

test("si Google rechaza el acceso, la próxima vez pide otro", async () => {
  let n = 0;
  const g = google(() => (n++ ? res(200, {}) : res(401, {})));
  await assert.rejects(g.push(TOK, { t: "casa" }));
  assert.equal(await g.push(TOK, { t: "casa" }), "ok");
  assert.equal(g.pedidos.filter((p) => p.url.includes("oauth2")).length, 2);
});

test("una cuenta de servicio rota se nota al armar, sin mostrar la clave", () => {
  assert.throws(() => crearPush("{}"), /cuenta de servicio/);
  assert.throws(() => crearPush(JSON.stringify({ project_id: "../otro", client_email: "a", private_key: "SECRETA" })), (e) => !e.message.includes("SECRETA"));
});
