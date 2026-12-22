// Herramientas de las teles (1.3): qué orden le llega a la tele para cada herramienta, sin red ni Cloudflare.
import { test } from "node:test";
import assert from "node:assert/strict";
import * as tele from "../src/modulos/tele.js";

function falso({ pluto = [] } = {}) {
  const llamadas = [];
  const ctx = {
    telesDirecto: async () => [{ id: "t1", nombre: "Tele de prueba", defecto: true, apps_ok: ["org.smarttube.stable"] }],
    pedirTele: async (id, cmd, args) => {
      llamadas.push({ id, cmd, args });
      if (cmd === "pluto_find") return { results: pluto };
      return { message: "ok " + cmd };
    },
    pedir: async () => { throw new Error("sin celular"); },
  };
  return { ctx, llamadas };
}

test("youtube_tele: id, búsqueda y buscar-y-poner-el-primero van como enlaces https", async () => {
  const { ctx, llamadas } = falso();
  await tele.usar("youtube_tele", { video: "https://youtu.be/dQw4w9WgXcQ" }, ctx);
  await tele.usar("youtube_tele", { buscar: "hola soy germán" }, ctx);
  await tele.usar("youtube_tele", { buscar: "lofi", primero: true }, ctx);
  assert.deepEqual(llamadas.map((l) => [l.cmd, l.args.url]), [
    ["open_url", "https://www.youtube.com/watch?v=dQw4w9WgXcQ"],
    ["open_url", "https://www.youtube.com/results?search_query=hola%20soy%20germ%C3%A1n"],
    ["open_url", "https://www.youtube.com/results?search_query=lofi&method=play"],
  ]);
  await assert.rejects(tele.usar("youtube_tele", { video: "no es un video" }, ctx));
});

test("musica_tele: id de canción → music.youtube.com", async () => {
  const { ctx, llamadas } = falso();
  await tele.usar("musica_tele", { cancion: "dQw4w9WgXcQ" }, ctx);
  assert.equal(llamadas[0].args.url, "https://music.youtube.com/watch?v=dQw4w9WgXcQ");
});

test("telegram_tele: solo posts con número", async () => {
  const { ctx, llamadas } = falso();
  await tele.usar("telegram_tele", { enlace: "https://t.me/un_canal/123" }, ctx);
  assert.equal(llamadas[0].args.url, "https://t.me/un_canal/123");
  for (const malo of ["https://t.me/+invitacion", "https://t.me/un_canal", "https://evil.com/t.me/a/1", "https://t.me/joinchat/abc"])
    await assert.rejects(tele.usar("telegram_tele", { enlace: malo }, ctx), malo);
});

test("pluto_tele: siempre por id; por nombre busca y, si hay varios, pide elegir", async () => {
  const pluto = [{ id: "609AE5CD48D3200007B0A98E", name: "Comedy Central South Park" }, { id: "609ae5cd48d3200007b0a98f", name: "South Park: Colección Cartman" }];
  const { ctx, llamadas } = falso({ pluto });
  const varios = await tele.usar("pluto_tele", { canal: "South Park" }, ctx);
  assert.match(varios, /609ae5cd48d3200007b0a98e/);
  assert.equal(llamadas.filter((l) => l.cmd === "open_url").length, 0);
  await tele.usar("pluto_tele", { canal: "Comedy Central South Park" }, ctx);
  await tele.usar("pluto_tele", { canal: "609ae5cd48d3200007b0a98f" }, ctx);
  assert.deepEqual(llamadas.filter((l) => l.cmd === "open_url").map((l) => l.args.url),
    ["https://pluto.tv/live-tv/609ae5cd48d3200007b0a98e", "https://pluto.tv/live-tv/609ae5cd48d3200007b0a98f"]);
});

test("abrir_app_tele: por el camino directo solo las apps permitidas", async () => {
  const { ctx } = falso();
  await assert.rejects(tele.usar("abrir_app_tele", { paquete: "com.android.vending" }, ctx), /no está permitida/);
  assert.equal(await tele.usar("abrir_app_tele", { paquete: "org.smarttube.stable" }, ctx), "ok open_app");
});

test("todas las herramientas tienen nombre, título, descripción y esquema", () => {
  const nombres = new Set();
  for (const h of tele.herramientas) {
    assert.ok(h.name && h.title && h.description.length > 20 && h.inputSchema && h.inputSchema.type === "object", h.name);
    assert.ok(!nombres.has(h.name), "repetida: " + h.name);
    nombres.add(h.name);
  }
});

test("tecla_tele: un solo viaje con Hija 3.9; de a una con una Hija vieja", async () => {
  for (const [vieja, viajes] of [[false, 1], [true, 11]]) {
    const enviadas = [];
    const ctx = {
      telesDirecto: async () => [],
      pedir: async (op, a) => {
        if (op === "teles") return { teles: [] };
        const args = JSON.parse(a.args);
        enviadas.push(args);
        return vieja ? { message: args.key } : { message: args.key, veces: args.veces };
      },
    };
    await tele.usar("tecla_tele", { tecla: "volume_down", veces: 11 }, ctx);
    assert.equal(enviadas.length, viajes);
    assert.equal(enviadas[0].veces, 11);
  }
});

test("tiempos_tele: muestra cada tramo", async () => {
  const ctx = { tiempos: async () => [{ at: 0, herramienta: "volumen_tele", ms: 1500, tramos: [{ camino: "celular", cmd: "tv_volume", ms: 1400, ok: true, ms_mama: 900, ms_tele: 300, ruta: "wifi" }] }] };
  const r = await tele.usar("tiempos_tele", {}, ctx);
  assert.match(r, /volumen_tele: 1\.5 s — tv_volume por celular \(wifi\) 1\.4 s, Mamá↔tele 0\.9 s, en la tele 0\.3 s/);
});

test("Mochi Play: solo si está permitida, ids opacos y búsqueda limpia", async () => {
  const llamadas = [];
  const ctx = (apps) => ({
    telesDirecto: async () => [{ id: "t1", nombre: "Tele de prueba", defecto: true, apps_ok: apps }],
    pedirTele: async (id, cmd, args) => {
      llamadas.push({ cmd, args });
      if (args.accion === "canales") return { canales: [{ id: "c0123456789abcdef", nombre: "TVN", favorito: true }] };
      return { message: "ok" };
    },
    pedir: async () => { throw new Error("sin celular"); },
  });
  await assert.rejects(() => tele.usar("player_tele", { buscar: "TVN" }, ctx([])), /no está permitida/);
  await tele.usar("player_tele", { buscar: "TVN'; rm -rf /" }, ctx(["com.mochi.player"]));
  assert.deepEqual(llamadas.map((l) => l.args), [{ accion: "canales", buscar: "TVN rm -rf" }, { accion: "poner", id: "c0123456789abcdef" }]);
  await assert.rejects(() => tele.usar("player_tele", { id: "http://x" }, ctx(["com.mochi.player"])), /Id inválido/);
});

test("anime en la tele: mismos argumentos que el celular, revisados, y respeta el permiso", async () => {
  const llamadas = [];
  const con = (r, apps = ["com.mochi.player"]) => ({
    telesDirecto: async () => [{ id: "t1", nombre: "Tele de prueba", defecto: true, apps_ok: apps }],
    pedirTele: async (id, cmd, args) => { llamadas.push([cmd, args]); if (r instanceof Error) throw r; return r; },
    pedir: async () => { throw new Error("sin celular"); },
  });
  assert.match(await tele.usar("player_ver_anime_tele", { nombres: ["Serial Experiments Lain"], capitulo: 1 }, con({ titulo: "Serial Experiments Lain · 1", message: "ok" })), /en la tele: Serial Experiments Lain · 1/);
  assert.match(await tele.usar("player_ver_anime_tele", { nombres: ["Kusuriya"] }, con({ elegir: [{ titulo: "A", serie: "a", capitulos: 24, ultimo: 24 }] })), /no abrí nada[^]*serie: a/);
  assert.match(await tele.usar("player_ver_anime_tele", { nombres: ["Lain"], solo_buscar: true }, con({ series: [{ titulo: "Lain", serie: "lain", capitulos: 13, ultimo: 13 }] })), /capítulo 13/);
  assert.match(await tele.usar("player_control_tele", { accion: "adelantar", segundos: 85 }, con({ ok: true, titulo: "Lain · 1" })), /Listo, en la tele: Lain · 1/);
  assert.match(await tele.usar("player_estado_tele", {}, con({ viendo: false })), /No hay nada puesto en Mochi Play de la tele/);
  assert.deepEqual(llamadas, [
    ["player", { nombres: ["Serial Experiments Lain"], capitulo: 1, accion: "ver_anime" }],
    ["player", { nombres: ["Kusuriya"], accion: "ver_anime" }],
    ["player", { nombres: ["Lain"], accion: "buscar_anime" }],
    ["player", { que: "adelantar", segundos: 85, accion: "control" }],
    ["player", { accion: "estado" }],
  ]);
  llamadas.length = 0;
  for (const [n, a] of [["player_ver_anime_tele", {}], ["player_ver_anime_tele", { serie: "https://x.y/z" }], ["player_ver_anime_tele", { nombres: ["Naruto"], capitulo: -1 }],
    ["player_ver_anime_tele", { nombres: ["Naruto"], audio: "latino" }], ["player_control_tele", { accion: "instalar" }], ["player_control_tele", { accion: "ir_a" }]])
    await assert.rejects(() => tele.usar(n, a, con({})), n + JSON.stringify(a));
  await assert.rejects(() => tele.usar("player_ver_anime_tele", { nombres: ["Naruto"] }, con({}, [])), /no está permitida/);
  assert.equal(llamadas.length, 0);
  await assert.rejects(() => tele.usar("player_estado_tele", {}, con(new Error("accion: canales, recientes, poner o seguir"))), /Mochi Hija 3\.12/);
});

test("Mochi Play cerrada en la tele: para ver algo la abre y repite sola; para preguntar no tapa nada", async () => {
  const con = (fallas, error = "Mochi Player no contestó a tiempo en la tele. Prueba de nuevo") => {
    const llamadas = [];
    return { llamadas, ctx: {
      telesDirecto: async () => [{ id: "t1", nombre: "Tele de prueba", defecto: true, apps_ok: ["com.mochi.player"] }],
      pedirTele: async (id, cmd, args) => {
        llamadas.push(cmd === "player" ? args.accion : cmd + " " + args.package);
        if (cmd === "player" && fallas-- > 0) throw new Error(error);
        return args.accion === "canales" ? { canales: [{ id: "c0123456789abcdef", nombre: "TVN" }] } : { titulo: "InuYasha · 15", message: "ok" };
      },
      esperar: async () => {}, pedir: async () => { throw new Error("sin celular"); } } };
  };
  const ver = { nombres: ["InuYasha"], capitulo: 15 };
  let x = con(1);
  assert.match(await tele.usar("player_ver_anime_tele", ver, x.ctx), /InuYasha · 15/);
  assert.deepEqual(x.llamadas, ["ver_anime", "open_app com.mochi.player", "ver_anime"]);
  x = con(0); await tele.usar("player_ver_anime_tele", ver, x.ctx);
  assert.deepEqual(x.llamadas, ["ver_anime"]);   // abierta: una sola orden
  x = con(9);
  await assert.rejects(() => tele.usar("player_ver_anime_tele", ver, x.ctx), /no contestó/);
  assert.deepEqual(x.llamadas, ["ver_anime", "open_app com.mochi.player", "ver_anime", "ver_anime"]);   // la abre una sola vez y se rinde
  x = con(1, "Falta Mochi Player 4.3 o más nueva en esta tele");
  await tele.usar("player_tele", { buscar: "TVN" }, x.ctx);
  assert.deepEqual(x.llamadas, ["canales", "open_app com.mochi.player", "canales", "poner"]);
  x = con(1, "Falta Mochi Player 4.3 o más nueva en esta tele");
  await tele.usar("seguir_player_tele", {}, x.ctx);
  assert.deepEqual(x.llamadas, ["seguir", "open_app com.mochi.player", "seguir"]);
  for (const [n, a] of [["player_estado_tele", {}], ["player_control_tele", { accion: "pausa" }], ["canales_player_tele", {}], ["seguir_player_tele", { solo_lista: true }], ["player_ver_anime_tele", { ...ver, solo_buscar: true }]]) {
    x = con(1);
    await assert.rejects(() => tele.usar(n, a, x.ctx), /esté cerrada/, n);
    assert.equal(x.llamadas.length, 1, n);
  }
  x = con(1, "El sitio de anime está lento: no abrí nada. Prueba de nuevo");   // otro error: no se abre ni se repite
  await assert.rejects(() => tele.usar("player_ver_anime_tele", ver, x.ctx), /lento/);
  assert.equal(x.llamadas.length, 1);
});
