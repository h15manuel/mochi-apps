// Pruebas de la lectura de canales públicos de Telegram (node --test).
import { test } from "node:test";
import assert from "node:assert/strict";
import { leerPagina, nombreCanal, videosCanal, cuando } from "../src/modulos/tgcanal.js";

const post = (canal, id, { video = true, texto = "", fecha = "2026-12-21T01:00:00+00:00", dur = "24:10", preview = false } = {}) =>
  `<div class="tgme_widget_message_wrap js-widget_message_wrap"><div class="tgme_widget_message" data-post="${canal}/${id}">` +
  (video ? `<a class="tgme_widget_message_video_player js-message_video_player"><time class="message_video_duration js-message_video_duration">${dur}</time></a>` : "") +
  (preview ? `<a class="link_preview_video_player js-message_video_player"></a>` : "") +
  `<div class="tgme_widget_message_text js-message_text" dir="auto">${texto}</div>` +
  `<a class="tgme_widget_message_date"><time datetime="${fecha}" class="time">01:00</time></a></div></div>`;

test("nombre del canal desde varias formas", () => {
  assert.equal(nombreCanal("@MaoAnime"), "MaoAnime");
  assert.equal(nombreCanal("https://t.me/s/MaoAnime/55"), "MaoAnime");
  assert.equal(nombreCanal("t.me/MaoAnime"), "MaoAnime");
  assert.equal(nombreCanal("mal canal; rm"), null);
  assert.equal(nombreCanal("https://evil.com/x"), null);
});

test("solo posts con video, del canal pedido, el más nuevo primero", () => {
  const html = '<div class="tgme_channel_info"></div>' + post("Mao", 10, { texto: "Capítulo 1 &amp; más<br>HD" }) +
    post("Mao", 12, { texto: "Capítulo 2" }) + post("Mao", 11, { video: false, texto: "solo texto" }) +
    post("Otro", 99, { texto: "reenviado" }) + post("Mao", 13, { video: false, preview: true, texto: "link con video" });
  const v = leerPagina(html, "mao");
  assert.deepEqual(v.map((x) => x.post), [12, 10]);
  assert.equal(v[1].texto, "Capítulo 1 & más HD");
  assert.equal(v[0].enlace, "https://t.me/Mao/12");
  assert.equal(v[0].duracion, "24:10");
});

test("canal privado o inexistente da un error claro", async () => {
  const f302 = async () => ({ status: 302, ok: false, text: async () => "" });
  await assert.rejects(() => videosCanal("Privado", "", 5, f302), /no es público/);
  const fvacio = async () => ({ status: 200, ok: true, text: async () => "<html>nada</html>" });
  await assert.rejects(() => videosCanal("Nada", "", 5, fvacio), /no es público/);
});

test("búsqueda va en ?q= y el texto se escapa", async () => {
  let pedida = "";
  const f = async (u) => { pedida = u; return { status: 200, ok: true, text: async () => '<div class="tgme_channel_info"></div>' + post("MaoAnime", 5) }; };
  const r = await videosCanal("MaoAnime", "capítulo 12 & fin", 5, f);
  assert.equal(pedida, "https://t.me/s/MaoAnime?q=" + encodeURIComponent("capítulo 12 & fin"));
  assert.equal(r.videos.length, 1);
});

test("fechas en hora de Chile", () => {
  const ahora = new Date("2026-12-21T15:00:00Z");
  assert.match(cuando("2026-12-21T13:00:00Z", ahora), /^hoy 10:00$/);
  assert.match(cuando("2026-12-20T13:00:00Z", ahora), /^ayer/);
});

test("entidades raras no rompen y &amp;lt; no se desescapa dos veces", () => {
  const html = '<div class="tgme_channel_info"></div>' + post("MaoAnime", 7, { texto: "a &#99999999; b &amp;lt;tag&amp;gt;" });
  const v = leerPagina(html, "MaoAnime");
  assert.equal(v[0].texto, "a  b &lt;tag&gt;".replace("  ", " "));
});

test("capítulo subido como archivo de video cuenta", () => {
  const doc = '<div class="tgme_widget_message_wrap js-widget_message_wrap"><div class="tgme_widget_message" data-post="MaoAnime/8">' +
    '<div class="tgme_widget_message_document_title accent_color" dir="auto">Mao 12 [1080p].mkv</div>' +
    '<a class="tgme_widget_message_date"><time datetime="2026-12-21T01:00:00+00:00" class="time">01:00</time></a></div></div>';
  const v = leerPagina(doc, "MaoAnime");
  assert.equal(v.length, 1);
  assert.match(v[0].texto, /Mao 12/);
});

import { terminos, calza, videosCanalVarios } from "../src/modulos/tgcanal.js";
const simple = (s) => String(s || "").normalize("NFD").replace(/\p{M}+/gu, "").toLowerCase().replace(/[^a-z0-9]+/g, " ").trim();

test("apodo + nombres reales: sin repetir y con tope", () => {
  assert.deepEqual(terminos("Mao", ["Los diarios de la boticaria", "The Apothecary Diaries", "mao", "Kusuriya no Hitorigoto"]),
    ["Mao", "Los diarios de la boticaria", "The Apothecary Diaries", "Kusuriya no Hitorigoto"]);
  assert.equal(terminos("a", ["b", "c", "d", "e", "f", "g", "h"]).length, 6);
});

test("calza por palabras en cualquier orden, sin falsos con palabras cortas", () => {
  const ts = ["Mao", "Apothecary Diaries", "Kusuriya no Hitorigoto"];
  assert.equal(calza("The Apothecary Diaries — Temporada 2 Cap 12", ts, simple), true);
  assert.equal(calza("Kusuriya no Hitorigoto 2nd Season 05", ts, simple), true);
  assert.equal(calza("Documental de los maoríes", ts, simple), false);
  assert.equal(calza("Gato con Botas", ts, simple), false);
});

test("buscar con varios nombres junta los posts y deja el más nuevo primero", async () => {
  const pagina = { "Mao": [3], "Los diarios de la boticaria": [7, 3], "The Apothecary Diaries": [9] };
  const f = async (u) => {
    const q = decodeURIComponent(new URL(u).searchParams.get("q") || "");
    const ids = pagina[q] || [];
    return { status: 200, ok: true, text: async () => '<div class="tgme_channel_info"></div>' + ids.map((i) => post("AnimeCanal", i)).join("") };
  };
  const r = await videosCanalVarios("AnimeCanal", "Mao", ["Los diarios de la boticaria", "The Apothecary Diaries"], 5, f);
  assert.deepEqual(r.videos.map((v) => v.post), [9, 7, 3]);
});
