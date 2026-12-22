// Pruebas del módulo Mochi Pavlok (node --test).
import { test } from "node:test";
import assert from "node:assert/strict";
import { usar, herramientas } from "../src/modulos/pavlok.js";

const ctxCon = (resp = {}) => { const pedidos = []; return { pedidos, pedir: async (op, a) => { pedidos.push([op, a]); return resp; } }; };

test("no existe herramienta de zap", () => {
  for (const h of herramientas) assert.ok(!/zap/i.test(h.name), h.name);
  assert.deepEqual(herramientas.find((h) => h.name === "pavlok_avisar").inputSchema.properties.tipo.enum, ["vibrar", "pitido"]);
});

test("zap y tipos raros se rechazan sin llegar al celular", async () => {
  for (const tipo of ["zap", "ZAP", "", "vibe", undefined]) {
    const ctx = ctxCon();
    await assert.rejects(() => usar("pavlok_avisar", { tipo }, ctx));
    assert.equal(ctx.pedidos.length, 0);
  }
});

test("avisar limita intensidad y veces", async () => {
  const ctx = ctxCon({ enviado: "vibrar 100 % ×5" });
  await usar("pavlok_avisar", { tipo: "vibrar", intensidad: 999, veces: 50 }, ctx);
  await usar("pavlok_avisar", { tipo: "pitido", intensidad: -3, veces: "x" }, ctx);
  assert.deepEqual(ctx.pedidos, [
    ["app", { app: "pavlok", metodo: "avisar", args: { tipo: "vibrar", intensidad: 100, veces: 5 } }],
    ["app", { app: "pavlok", metodo: "avisar", args: { tipo: "pitido", intensidad: 5, veces: 1 } }]]);
});

test("pausar exige booleano", async () => {
  await assert.rejects(() => usar("pavlok_pausar_avisos", { pausa: "sí" }, ctxCon()));
  const ctx = ctxCon();
  await usar("pavlok_pausar_avisos", { pausa: false }, ctx);
  assert.deepEqual(ctx.pedidos, [["app", { app: "pavlok", metodo: "pausar", args: { pausa: false } }]]);
});

test("estado y lecturas", async () => {
  assert.match(await usar("pavlok_estado", {}, ctxCon({ conectada: true, bateria: 80, nombre: "Pavlok 3" })), /batería 80 %/);
  assert.match(await usar("pavlok_estado", {}, ctxCon({ conectada: false })), /no está conectada/);
  assert.match(await usar("pavlok_alarmas", {}, ctxCon({ alarmas: [{ hora: "07:30", dias: "L-V", activa: true, vibracion: 60, pitido: 40, zap: 0 }] })), /07:30/);
  assert.match(await usar("pavlok_reglas", {}, ctxCon({ reglas: [] })), /No hay reglas/);
});
