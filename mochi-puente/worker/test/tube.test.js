// Lo nuevo de Mochi Tube para la IA: lista cerrada, y lo raro no llega al celular.
import { test } from "node:test";
import assert from "node:assert/strict";
import { usar } from "../src/modulos/youtube.js";
const con = (r) => { const pedidos = []; return { pedidos, pedir: async (op, a) => { pedidos.push([op, a]); return r; } }; };
const C = "UC" + "a".repeat(22);
test("gustos, no recomendar y grupos", async () => {
  assert.match(await usar("tube_gustos", {}, con({ volumen_estable: false, tamano: "normales", fondo: "con", altura: "abajo" })), /apagado; subtítulos normales, con fondo, abajo/);
  const o = con({ ok: true }); await usar("tube_no_recomendar", { accion: "ocultar", id: C, nombre: "X" }, o);
  assert.equal(o.pedidos[0][1].metodo, "ocultos"); assert.equal(o.pedidos[0][1].args.id, C);
  assert.match(await usar("tube_grupos", {}, con({ grupos: [{ nombre: "Noticias", canales: [{ id: C, nombre: "Canal" }] }] })), /Noticias: Canal/);
  for (const [h, a] of [["tube_gustos", { fondo: "rojo" }], ["tube_no_recomendar", { accion: "ocultar", id: "x" }], ["tube_no_recomendar", { accion: "borrar", id: C }], ["tube_grupos", { accion: "borrar", grupo: "N", canal: C }], ["tube_grupos", { accion: "agregar", grupo: "N", nombre: "solo nombre" }]]) {
    const c = con({}); await assert.rejects(() => usar(h, a, c)); assert.equal(c.pedidos.length, 0);
  }
});
