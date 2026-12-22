// Pruebas del módulo TMPlayer del celular (node --test).
import { test } from "node:test";
import assert from "node:assert/strict";
import { usar } from "../src/modulos/tmplayer.js";

const ctxCon = () => { const pedidos = []; return { pedidos, pedir: async (op, a) => { pedidos.push([op, a]); return {}; } }; };

test("enlace de post: se abre con TMPlayer", async () => {
  const ctx = ctxCon();
  await usar("telegram_celular", { enlace: "https://t.me/MaoAnime/120" }, ctx);
  assert.deepEqual(ctx.pedidos, [["abrir", { url: "https://t.me/MaoAnime/120", app: "tmplayer" }]]);
});

test("enlaces que no son posts no pasan", async () => {
  for (const e of ["https://evil.com/x/1", "https://t.me/+invitacion", "https://t.me/joinchat/abc", "javascript:alert(1)"]) {
    await assert.rejects(() => usar("telegram_celular", { enlace: e }, ctxCon()));
  }
});

test("seguir viendo y búsqueda abren TMPlayer", async () => {
  const ctx = ctxCon();
  await usar("seguir_viendo_celular", {}, ctx);
  await usar("seguir_viendo_celular", { buscar: true }, ctx);
  assert.deepEqual(ctx.pedidos, [["tmplayer", { abrir: "continue" }], ["tmplayer", { abrir: "search" }]]);
});
