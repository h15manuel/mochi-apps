// Pruebas del módulo Mochi Tube (node --test).
import { test } from "node:test";
import assert from "node:assert/strict";
import { usar, herramientas } from "../src/modulos/youtube.js";

const ctxCon = (resp = {}) => { const pedidos = []; return { pedidos, pedir: async (op, a) => { pedidos.push([op, a]); return resp; } }; };
const ID = "dQw4w9WgXcQ";

test("ninguna herramienta toca la cuenta ni ajustes", () => {
  for (const h of herramientas) assert.ok(!/cuenta|historial|gusta|suscri|vincul|instal|ajuste/i.test(h.name), h.name);
});

test("control: acciones raras y segundos vacíos no llegan al celular", async () => {
  for (const a of [{}, { accion: "borrar" }, { accion: "adelantar" }, { accion: "adelantar", segundos: 0 }, { accion: "ir", segundos: "x" }]) {
    const ctx = ctxCon(); await assert.rejects(() => usar("tube_control", a, ctx)); assert.equal(ctx.pedidos.length, 0);
  }
});

test("control: límites y lugar", async () => {
  const ctx = ctxCon({ donde: "tele" });
  assert.match(await usar("tube_control", { accion: "adelantar", segundos: -99999 }, ctx), /en la tele/);
  await usar("tube_control", { accion: "ir", segundos: -5 }, ctx); await usar("tube_control", { accion: "pausa", segundos: 9 }, ctx);
  assert.deepEqual(ctx.pedidos.map((p) => p[1]), [
    { app: "tube", metodo: "control", args: { accion: "adelantar", segundos: -3600 } },
    { app: "tube", metodo: "control", args: { accion: "ir", segundos: 0 } }, { app: "tube", metodo: "control", args: { accion: "pausa" } }]);
});

test("a la tele: id limpio, enlaces ajenos rechazados", async () => {
  const ctx = ctxCon({ tele: "Tele de prueba" });
  assert.match(await usar("tube_a_la_tele", { accion: "enviar", video: `https://youtu.be/${ID}?t=9`, segundos: 61, tele: "Tele de prueba\n" }, ctx), /Tele de prueba/);
  assert.deepEqual(ctx.pedidos[0][1].args, { accion: "enviar", id: ID, segundos: 61, tele: "Tele de prueba" });
  for (const video of ["https://malo.com/x", "corto", ID + "x"]) await assert.rejects(() => usar("tube_a_la_tele", { accion: "enviar", video }, ctx));
  await assert.rejects(() => usar("tube_a_la_tele", { accion: "apagar" }, ctx)); assert.equal(ctx.pedidos.length, 1);
});

test("cola y estado", async () => {
  const ctx = ctxCon({ cola: [{ id: ID, titulo: "Uno" }], donde: "celular" });
  assert.match(await usar("tube_cola", {}, ctx), /1\. Uno/); assert.match(await usar("tube_cola", { video: ID, titulo: "Dos" }, ctx), /cola, en el celular/);
  assert.match(await usar("tube_estado", {}, ctxCon({ donde: "celular", sonando: true, titulo: "Uno", canal: "C", seg: 61, dura: 3661, teles: ["Tele de prueba"] })), /Suena en el celular: «Uno» — C · 1:01 de 1:01:01.*Tele de prueba/);
  assert.match(await usar("tube_estado", {}, ctxCon({ donde: "nada", teles: [] })), /ningún video/);
});

test("abrir_video sigue igual", async () => {
  const ctx = ctxCon(); await usar("abrir_video", { video: ID }, ctx);
  assert.deepEqual(ctx.pedidos, [["abrir", { url: "https://www.youtube.com/watch?v=" + ID, app: "mochitube" }]]);
});
