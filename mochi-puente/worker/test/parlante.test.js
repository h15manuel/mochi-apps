// Módulo Parlante (1.8): qué orden le llega al celular para cada herramienta, sin red ni Cloudflare.
import { test } from "node:test";
import assert from "node:assert/strict";
import * as parlante from "../src/modulos/parlante.js";

function falso(respuesta = {}) {
  const pedidos = [];
  const ctx = {
    pedir: async (op, args) => { pedidos.push({ op, args }); return { parlante: "JBL Charge 5 Wi-Fi", sonando: "Kura Kura", artista: "Ado", formato: "Opus 160 kbps", en_cola: 3, volumen: 40, ...respuesta }; },
    resolver: async (ids) => ids.map((id) => ({ id, title: "t-" + id, artists: [{ name: "Ado" }], thumbnailUrl: "https://i/x.jpg", duration: 200 })),
    recordar: async () => {},
  };
  return { ctx, pedidos };
}

test("musica_parlante con ids y radio=false: manda la cola con título, artista y portada", async () => {
  const { ctx, pedidos } = falso();
  const t = await parlante.usar("musica_parlante", { canciones: ["gh87sZtbYTA", "p_hf6YBzhw0"], radio: false, empezar_en: 2 }, ctx);
  assert.equal(pedidos.length, 1);
  assert.equal(pedidos[0].op, "parlante");
  assert.equal(pedidos[0].args.accion, "cargar");
  assert.equal(pedidos[0].args.empezar, 1);
  assert.deepEqual(pedidos[0].args.canciones[0], { id: "gh87sZtbYTA", title: "t-gh87sZtbYTA", artist: "Ado", thumb: "https://i/x.jpg" });
  assert.match(t, /Sonando en JBL/);
});

test("avisa si el parlante está en volumen 0 o en silencio", async () => {
  let r = falso({ volumen: 0 });
  assert.match(await parlante.usar("musica_parlante", { canciones: ["gh87sZtbYTA"], radio: false }, r.ctx), /volumen 0 %/);
  r = falso({ silencio: true, volumen: 40 });
  assert.match(await parlante.usar("musica_parlante", { canciones: ["gh87sZtbYTA"], radio: false }, r.ctx), /SILENCIO/);
  r = falso({ volumen: 30 });
  assert.doesNotMatch(await parlante.usar("musica_parlante", { canciones: ["gh87sZtbYTA"], radio: false }, r.ctx), /Ojo/);
});

test("controles y volumen: órdenes simples", async () => {
  const { ctx, pedidos } = falso();
  await parlante.usar("control_parlante", { accion: "siguiente" }, ctx);
  await parlante.usar("volumen_parlante", { cambio: -10 }, ctx);
  await parlante.usar("volumen_parlante", { silencio: true }, ctx);
  assert.deepEqual(pedidos.map((p) => p.args), [
    { accion: "control", que: "siguiente", segundos: undefined },
    { accion: "volumen", cambio: -10 },
    { accion: "volumen", silencio: true },
  ]);
  await assert.rejects(parlante.usar("volumen_parlante", {}, ctx));
});

test("otro parlante por nombre", async () => {
  const { ctx, pedidos } = falso();
  await parlante.usar("apagar_parlante", { parlante: "Musica" }, ctx);
  assert.deepEqual(pedidos[0].args, { accion: "apagar", nombre: "Musica" });
});

test("que_suena_parlante arma un texto legible", async () => {
  const { ctx } = falso({ ip: "192.168.0.113", app: "Default Media Receiver", estado: "PLAYING", titulo: "Kura Kura", artista: "Ado",
    posicion: 65, duracion: 192, siguientes: ["Shoka — Ado"], quedan: 48 });
  const t = await parlante.usar("que_suena_parlante", {}, ctx);
  assert.match(t, /Suena: Kura Kura — Ado \(1:05 \/ 3:12\)/);
  assert.match(t, /Después: Shoka — Ado/);
  assert.match(t, /Quedan 48/);
});

test("todas las herramientas tienen nombre, descripción y esquema", () => {
  for (const h of parlante.herramientas) {
    assert.ok(h.name && h.description && h.inputSchema && h.inputSchema.type === "object", h.name);
  }
});

test("1.11: la radio que completa la cola se pide por el celular", async () => {
  const { ctx, pedidos } = falso();
  const real = globalThis.fetch;
  globalThis.fetch = async () => new Response("", { status: 403 });
  try { await parlante.usar("musica_parlante", { canciones: ["gh87sZtbYTA"] }, ctx); } finally { globalThis.fetch = real; }
  assert.deepEqual(pedidos.map((p) => p.op), ["youtube", "parlante"]);
  assert.equal(pedidos[0].args.videoId, "gh87sZtbYTA");
});

test("1.11.1: solo dice Sonando si el parlante lo confirmó", async () => {
  const uno = { canciones: ["gh87sZtbYTA"], radio: false };
  assert.match(await parlante.usar("musica_parlante", uno, falso({ estado: "PLAYING" }).ctx), /^Sonando en JBL/);
  assert.match(await parlante.usar("musica_parlante", uno, falso({ estado: "BUFFERING" }).ctx), /^Cargando/);
});
