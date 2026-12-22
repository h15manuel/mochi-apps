// 1.11: las búsquedas van por el celular y, si no puede, directo. Sin red.
import { test } from "node:test";
import assert from "node:assert/strict";
import { gzipSync } from "node:zlib";
import { buscarCanciones, radio } from "../src/modulos/ytmusic.js";

const RESPUESTA = { x: [{ musicResponsiveListItemRenderer: { playlistItemData: { videoId: "GtPLYvYeZ_4" },
  flexColumns: [{ musicResponsiveListItemFlexColumnRenderer: { text: { runs: [{ text: "うっせぇわ" }] } } }] } }] };
const gz = gzipSync(JSON.stringify(RESPUESTA)).toString("base64");

async function conFetch(falso, fn) {
  const real = globalThis.fetch;
  globalThis.fetch = falso;
  try { return await fn(); } finally { globalThis.fetch = real; }
}

test("busca por el celular, sin salir desde Cloudflare", async () => {
  const pedidos = [];
  const ctx = { pedir: async (op, a) => { pedidos.push({ op, a }); return { gz }; } };
  const r = await conFetch(() => assert.fail("no debe usar fetch"), () => buscarCanciones(ctx, "Ado", 1));
  assert.equal(r[0].id, "GtPLYvYeZ_4");
  assert.equal(r[0].title, "うっせぇわ");
  assert.equal(pedidos[0].op, "youtube");
  assert.deepEqual([pedidos[0].a.sitio, pedidos[0].a.ruta, pedidos[0].a.query], ["musica", "search", "Ado"]);
});

test("si el celular no puede, intenta directo", async () => {
  const ctx = { pedir: async () => { throw new Error("sin celular"); } };
  const r = await conFetch(async () => new Response(JSON.stringify(RESPUESTA)), () => buscarCanciones(ctx, "Ado", 1));
  assert.equal(r[0].id, "GtPLYvYeZ_4");
});

test("si fallan los dos, dice el motivo del celular", async () => {
  const ctx = { pedir: async () => { throw new Error("sin celular"); } };
  await conFetch(async () => new Response("", { status: 403 }), () => assert.rejects(buscarCanciones(ctx, "Ado", 1), /sin celular/));
});

test("radio: al celular solo le llega el id; directo arma la lista", async () => {
  let datos, cuerpo;
  const ctx = { pedir: async (op, a) => { datos = a; return {}; } };
  await conFetch(async (u, o) => { cuerpo = JSON.parse(o.body); return new Response("{}"); }, () => radio(ctx, "GtPLYvYeZ_4"));
  assert.equal(datos.videoId, "GtPLYvYeZ_4");
  assert.equal(datos.playlistId, undefined);
  assert.equal(cuerpo.playlistId, "RDAMVMGtPLYvYeZ_4");
});
