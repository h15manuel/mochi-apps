// Pruebas del módulo Mochi Play del celular (node --test).
import { test } from "node:test";
import assert from "node:assert/strict";
import { usar, herramientas } from "../src/modulos/player.js";

const ctxCon = (...resp) => { const pedidos = []; return { pedidos, pedir: async (op, a) => { pedidos.push([op, a]); return resp.length > 1 ? resp.shift() : resp[0] || {}; } }; };

test("todas las herramientas tienen caso y ninguna acepta enlaces", async () => {
  for (const h of herramientas) {
    assert.ok(h.name.startsWith("player_"));
    assert.ok(!Object.keys(h.inputSchema.properties).some((k) => /url|enlace|link/i.test(k)), h.name);
  }
  assert.equal(await usar("otra_cosa", {}, ctxCon()), undefined);
});

test("último capítulo: sin número y con los nombres reales", async () => {
  const ctx = ctxCon({ abrir: "a0123456789abcdef", titulo: "Kusuriya no Hitorigoto 3rd Season · 12" });
  assert.match(await usar("player_ver_anime", { nombres: ["Kusuriya no Hitorigoto", "x", ""] }, ctx), /3rd Season · 12/);
  assert.deepEqual(ctx.pedidos, [["app", { app: "player", metodo: "ver_anime", args: { nombres: ["Kusuriya no Hitorigoto"] } }]]);
});

test("capítulo 0 vale, y lo inválido no llega al celular", async () => {
  const ok = ctxCon({ titulo: "X · 0" });
  await usar("player_ver_anime", { serie: "x", capitulo: 0, audio: "doblado" }, ok);
  assert.deepEqual(ok.pedidos[0][1].args, { serie: "x", capitulo: 0, audio: "doblado" });
  for (const a of [{}, { serie: "../x" }, { serie: "https://x.y/z" }, { nombres: ["Naruto"], capitulo: "x" }, { nombres: ["Naruto"], audio: "latino" }]) {
    const ctx = ctxCon();
    await assert.rejects(() => usar("player_ver_anime", a, ctx));
    assert.equal(ctx.pedidos.length, 0);
  }
});

test("si hay varias temporadas, no dice que abrió", async () => {
  const r = await usar("player_ver_anime", { nombres: ["Kusuriya"], capitulo: 5 }, ctxCon({ elegir: [{ titulo: "A", serie: "a", capitulos: 24, ultimo: 24 }, { titulo: "B", serie: "b", capitulos: 12, ultimo: 12 }] }));
  assert.match(r, /no abrí nada/); assert.doesNotMatch(r, /Abriendo/);
});

test("canal por nombre usa el primero; ids raros se rechazan", async () => {
  const ctx = ctxCon({ canales: [{ id: "c0123456789abcdef", nombre: "TVN" }] }, { titulo: "TVN" });
  assert.match(await usar("player_ver_canal", { buscar: "tvn" }, ctx), /TVN/);
  assert.deepEqual(ctx.pedidos[1][1], { app: "player", metodo: "ver", args: { id: "c0123456789abcdef" } });
  await assert.rejects(() => usar("player_ver_canal", { id: "http://x" }, ctxCon()));
});

test("seguir: lo último que sea video, o lo que se busca sin tildes", async () => {
  const rec = { recientes: [{ id: "r0123456789abcdee", titulo: "TVN", tipo: "canal" }, { id: "r0123456789abcdef", titulo: "Psyren · 9", tipo: "video", quedaste_min: 7 }] };
  const ctx = ctxCon(rec, {});
  assert.match(await usar("player_seguir", {}, ctx), /Psyren · 9 \(iba en el minuto 7\)/);
  assert.match(await usar("player_seguir", { buscar: "Psyrén" }, ctxCon(rec, {})), /Psyren/);
  await assert.rejects(() => usar("player_seguir", { buscar: "naruto" }, ctxCon(rec, {})));
});

test("control: solo acciones de la lista y segundos con tope", async () => {
  await assert.rejects(() => usar("player_control", { accion: "borrar" }, ctxCon()));
  await assert.rejects(() => usar("player_control", { accion: "ir_a" }, ctxCon()));
  const ctx = ctxCon({ titulo: "X" });
  await usar("player_control", { accion: "adelantar", segundos: 99999 }, ctx);
  await usar("player_control", { accion: "pausa", segundos: 5 }, ctx);
  assert.deepEqual(ctx.pedidos.map((p) => p[1].args), [{ accion: "adelantar", segundos: 10800 }, { accion: "pausa" }]);
});

test("el canal con el nombre exacto gana al parecido", async () => {
  const l = { canales: [{ id: "c0000000000000001", nombre: "EnerGeek FAN" }, { id: "c0000000000000002", nombre: "EnerGeek" }] };
  const ctx = ctxCon(l, { titulo: "EnerGeek" });
  await usar("player_ver_canal", { buscar: "energeek" }, ctx);
  assert.equal(ctx.pedidos[1][1].args.id, "c0000000000000002");
});

test("dormir: minutos con tope y 0 lo apaga", async () => {
  const ctx = ctxCon({});
  assert.match(await usar("player_control", { accion: "dormir", minutos: 999 }, ctx), /180 minutos/);
  assert.match(await usar("player_control", { accion: "dormir", minutos: 0 }, ctx), /apagado/);
  assert.deepEqual(ctx.pedidos.map((p) => p[1].args.minutos), [180, 0]);
});

test("series de otros sitios llevan prefijo; las de AnimeAV1 siguen igual", async () => {
  for (const serie of ["kusuriya-no-hitorigoto", "otro:psyren"]) {
    const ctx = ctxCon({ titulo: "X · 1" });
    await usar("player_ver_anime", { serie }, ctx);
    assert.equal(ctx.pedidos[0][1].args.serie, serie);
  }
  await assert.rejects(() => usar("player_ver_anime", { serie: "a:b:c" }, ctxCon()));
});

test("velocidad, saltar y avisarme", async () => {
  const ctx = ctxCon({ titulo: "X" });
  assert.match(await usar("player_control", { accion: "velocidad", velocidad: 1.25 }, ctx), /1.25×/);
  await assert.rejects(() => usar("player_control", { accion: "velocidad", velocidad: 3 }, ctxCon()));
  await usar("player_control", { accion: "saltar" }, ctx);
  assert.deepEqual(ctx.pedidos[1][1].args, { accion: "saltar" });
  assert.match(await usar("player_avisarme", { nombres: ["Psyren"] }, ctxCon({ titulo: "Psyren", activo: true })), /te aviso/);
  assert.match(await usar("player_avisarme", { nombres: ["Naruto"] }, ctxCon({ elegir: [{ titulo: "A", serie: "a" }] })), /no activé nada/);
  await assert.rejects(() => usar("player_avisarme", {}, ctxCon()));
});

test("el que me toca y la temporada van a la biblioteca; lo raro no llega", async () => {
  const ctx = ctxCon({ abrir: "a0123456789abcdef", titulo: "Spy x Family · Temporada 2 · 10" });
  assert.match(await usar("player_ver_anime", { nombres: ["Spy x Family"], temporada: 2, capitulo: 10 }, ctx), /Temporada 2 · 10/);
  assert.deepEqual(ctx.pedidos[0][1].args, { nombres: ["Spy x Family"], capitulo: 10, temporada: 2 });
  const ctx2 = ctxCon({ abrir: "a0123456789abcdef", titulo: "Frieren · 4" });
  await usar("player_ver_anime", { nombres: ["Frieren"], en_que_voy: true }, ctx2);
  assert.deepEqual(ctx2.pedidos[0][1].args, { nombres: ["Frieren"], en_que_voy: true });
  const ctx3 = ctxCon({});
  for (const malo of [{ nombres: ["X"], temporada: 0 }, { nombres: ["X"], temporada: 1.5 }, { nombres: ["X"], temporada: 99 }, { serie: "frieren", en_que_voy: true }])
    await assert.rejects(usar("player_ver_anime", malo, ctx3));
  assert.equal(ctx3.pedidos.length, 0);
});

test("la tele no recibe temporada ni en_que_voy", async () => {
  const tele = (await import("../src/modulos/tele.js")).herramientas.find((h) => h.name === "player_ver_anime_tele");
  assert.ok(!("temporada" in tele.inputSchema.properties) && !("en_que_voy" in tele.inputSchema.properties));
});

test("gustos y descargas: lista cerrada, y lo raro no llega al celular", async () => {
  const g = ctxCon({ volumen_estable: true, tamano: "grandes", fondo: "sin", altura: "arriba" });
  assert.match(await usar("player_gustos", { volumen_estable: true, tamano: "grandes", otra: 1 }, g), /encendido; subtítulos grandes, sin fondo, más arriba/);
  assert.deepEqual(g.pedidos[0][1], { app: "player", metodo: "gustos", args: { volumen_estable: true, tamano: "grandes" } });
  const d = ctxCon({ titulo: "Ranma ½ · 5", ya_estaba: false });
  assert.match(await usar("player_descargar", { nombres: ["Ranma ½"], capitulo: 5 }, d), /A la cola de descargas: Ranma ½ · 5/);
  const p = ctxCon({ descargas: [{ titulo: "X · 1", estado: "pausada", porciento: 40, motivo: "Llegaste al tope de 10 GB" }], usados_mb: 2048, tope_gb: 10 });
  assert.match(await usar("player_descargas", { pausar: false }, p), /2\.0 GB de 10 GB[\s\S]*en pausa 40 % · Llegaste/);
  assert.equal(p.pedidos[0][1].metodo, "descargas_pausar");
  for (const [h, a] of [["player_gustos", { tamano: "enormes" }], ["player_gustos", { volumen_estable: "sí" }], ["player_descargar", { nombres: ["X y"] }], ["player_descargar", { nombres: ["X y"], capitulo: 1.5 }], ["player_descargar", { serie: "../x", capitulo: 1 }]]) {
    const c = ctxCon(); await assert.rejects(() => usar(h, a, c)); assert.equal(c.pedidos.length, 0);
  }
  assert.ok(!herramientas.some((h) => /borrar|temporada_entera/.test(h.name)));
});
