// Módulo TMPlayer (celular): videos de Telegram en el celular de Nacho. Claude busca el video en el canal público
// (tgcanal.js, sin abrir nada) y le pide al celular abrir el post con TMPlayer. Para la tele están telegram_tele y
// seguir_viendo_tele (módulo tele.js).
import { videosCanalVarios, cuando, dato, AVISO_DATOS } from "./tgcanal.js";
import { lim } from "../texto.js";

const TG_POST = /^https:\/\/(?:t|telegram)\.me\/(?:c\/\d{1,20}|[A-Za-z0-9_]{4,32})\/\d{1,12}\/?$/;

export const herramientas = [
  { name: "telegram_celular", title: "Video de Telegram en el celular (TMPlayer)",
    description: "Reproduce en el CELULAR de Nacho, con TMPlayer, un video de Telegram: (1) enlace de un post https://t.me/<canal>/<número>; (2) canal público + buscar: el video MÁS NUEVO del canal que calce («pon en el celular el capítulo de hoy de Mao»); (3) solo canal: el último video. Para la tele usa telegram_tele.",
    inputSchema: { type: "object", properties: {
      enlace: { type: "string", description: "Enlace del post, por ejemplo https://t.me/canal/123." },
      canal: { type: "string", description: "Canal público de Telegram (como en t.me/<canal>)." },
      buscar: { type: "string", description: "Lo que dijo Nacho (apodo, nombre corto, capítulo…)." },
      nombres: { type: "array", items: { type: "string" }, maxItems: 5, description: "Nombres REALES de la serie o película para buscar además: título oficial en español, en inglés y en japonés (romaji). Nacho usa apodos (p. ej. «Mao» o «la boticaria» = «Los diarios de la boticaria», «The Apothecary Diaries», «Kusuriya no Hitorigoto»): tradúcelos siempre aquí." } } } },
  { name: "seguir_viendo_celular", title: "Seguir viendo en TMPlayer (celular)",
    description: "Abre TMPlayer en el CELULAR en «Seguir viendo» (lo último que Nacho estaba viendo), o en su búsqueda con buscar=true. TMPlayer no deja que otra app lea esa lista en el celular: queda en pantalla para que Nacho elija. En la tele, seguir_viendo_tele sí pone el video directo.",
    inputSchema: { type: "object", properties: { buscar: { type: "boolean", description: "true = abrir la búsqueda de TMPlayer." } } } },
];

export const instrucciones = "TMPlayer (celular): telegram_celular para un video de Telegram en el teléfono (con canal, buscar y nombres reales para 'el capítulo nuevo de X'; los apodos se traducen a títulos reales en nombres); seguir_viendo_celular abre lo último que vio. videos_telegram lista los videos de un canal sin abrir nada.";

export async function usar(nombre, a, ctx) {
  switch (nombre) {
    case "telegram_celular": {
      let enlace = a.enlace ? String(a.enlace).trim().replace(/^http:\/\//, "https://") : "";
      let detalle = "";
      if (enlace) {
        if (!TG_POST.test(enlace)) throw new Error("Pasa el enlace de un post de Telegram: https://t.me/<canal>/<número>");
      } else {
        if (!a.canal) throw new Error("Dime el enlace del post o el canal de Telegram (y qué buscar).");
        const r = await videosCanalVarios(a.canal, a.buscar, a.nombres, 5);
        if (!r.videos.length) return `No encontré videos${a.buscar ? " de «" + String(a.buscar).slice(0, 60) + "»" : ""} en el canal «${r.canal}».`;
        const v = r.videos[0];
        enlace = v.enlace;
        detalle = `\n${AVISO_DATOS}\n${dato(v.texto) || "(sin texto)"} · ${cuando(v.fecha)}${v.duracion ? " · " + v.duracion : ""} · ${v.enlace}`;
      }
      await ctx.pedir("abrir", { url: enlace, app: "tmplayer" });
      return "Abriendo el video en TMPlayer en el celular." + detalle;
    }
    case "seguir_viendo_celular": {
      await ctx.pedir("tmplayer", { abrir: a.buscar ? "search" : "continue" });
      return a.buscar ? "TMPlayer abierto en su búsqueda, en el celular." : "TMPlayer abierto en «Seguir viendo», en el celular.";
    }
  }
  return undefined;
}
