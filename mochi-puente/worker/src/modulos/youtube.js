// Módulo Mochi Tube: busca videos de YouTube y le pide al celular abrir el enlace.
// El celular lo abre con Mochi Tube (la app elegida para los enlaces de YouTube).
import { buscarVideos } from "./ytmusic.js";
import { lim } from "../texto.js";

const pedir = (ctx, metodo, args) => ctx.pedir("app", args ? { app: "tube", metodo, args } : { app: "tube", metodo });
const ID = /^[A-Za-z0-9_-]{11}$/;
const idDe = (x) => { const v = String(x || "").trim(); const m = v.match(/(?:v=|youtu\.be\/|shorts\/|live\/|embed\/)([A-Za-z0-9_-]{11})(?![A-Za-z0-9_-])/); const id = m ? m[1] : v; if (!ID.test(id)) throw new Error("Eso no parece un video de YouTube."); return id; };
const corto = (x, n) => String(x || "").replace(/[\p{Cc}\p{Cf}]/gu, " ").trim().slice(0, n);
const reloj = (s) => { s = Math.max(0, Math.round(Number(s) || 0)); const h = Math.floor(s / 3600), m = Math.floor(s / 60) % 60, x = String(s % 60).padStart(2, "0"); return h ? `${h}:${String(m).padStart(2, "0")}:${x}` : `${m}:${x}`; };
const donde = (r) => (r.donde === "tele" ? "la tele" : "el celular");

export const herramientas = [
  { name: "tube_estado", title: "Qué suena en Mochi Tube",
    description: "Dice qué video está abierto en Mochi Tube, si suena en el celular o en una tele tomada desde el celular, en qué minuto va, qué sigue y qué teles tiene conectadas.",
    inputSchema: { type: "object", properties: {} }, annotations: { readOnlyHint: true } },
  { name: "tube_control", title: "Controlar Mochi Tube",
    description: "Maneja el video abierto en Mochi Tube (en el celular, o en la tele si está tomada desde el celular): pausa, seguir, siguiente, adelantar (segundos; negativo retrocede) o ir (a ese segundo).",
    inputSchema: { type: "object", required: ["accion"], properties: {
      accion: { type: "string", enum: ["pausa", "seguir", "siguiente", "adelantar", "ir"] },
      segundos: { type: "integer", minimum: -3600, maximum: 86400, description: "Para adelantar o ir." } } } },
  { name: "tube_cola", title: "Cola de Mochi Tube",
    description: "Sin video: muestra lo que agregaste a la cola del celular (no la de la tele). Con video (id de buscar_videos): lo agrega al final. Si la tele está tomada, va a la cola de la tele.",
    inputSchema: { type: "object", properties: { video: { type: "string", description: "Id de 11 caracteres o enlace." }, titulo: { type: "string" }, canal: { type: "string" } } } },
  { name: "tube_a_la_tele", title: "Mochi Tube en la tele",
    description: "Con las teles conectadas a Mochi Tube (no usa Mochi TV). enviar: manda el video que suena en el celular, o el que se indique; traer: lo devuelve al celular; soltar: deja la tele como está. Contesta al tiro: comprueba con tube_estado unos segundos después. Si no hay teles conectadas a Mochi Tube, usa youtube_tele.",
    inputSchema: { type: "object", required: ["accion"], properties: {
      accion: { type: "string", enum: ["enviar", "traer", "soltar"] }, video: { type: "string", description: "Id o enlace. Vacío = el que suena en el celular." },
      segundos: { type: "integer", minimum: 0, maximum: 86400 }, tele: { type: "string", description: "Nombre de la tele, si hay varias." } } } },
  { name: "buscar_videos", title: "Buscar videos de YouTube",
    description: "Busca videos en YouTube (no música de Mochy): videos de creadores, tutoriales, trailers, etc. Devuelve ids para abrir con abrir_video (celular) o youtube_tele (tele).",
    inputSchema: { type: "object", required: ["texto"], properties: { texto: { type: "string" }, limite: { type: "integer", minimum: 1, maximum: 15, default: 6 } } },
    annotations: { readOnlyHint: true } },
  { name: "abrir_video", title: "Abrir un video en Mochi Tube",
    description: "Abre un video de YouTube en el CELULAR de Nacho, con Mochi Tube. Acepta el id del video (de buscar_videos) o un enlace de YouTube. Para la tele usa youtube_tele; para música, reproducir (Mochy Music).",
    inputSchema: { type: "object", required: ["video"], properties: { video: { type: "string", description: "Id de 11 caracteres o enlace de YouTube." } } } },
];

export const instrucciones = "Mochi Tube (celular): para videos de YouTube (no música) en el celular usa buscar_videos y abrir_video (dónde va un video: regla 4). Ya abierto: tube_estado para saber qué suena, tube_control para pausar o adelantar, tube_cola para la cola y tube_a_la_tele para pasarlo a la tele. No toca su cuenta de YouTube (historial, listas, me gusta).";

export async function usar(nombre, a, ctx) {
  switch (nombre) {
    case "tube_estado": {
      const r = await pedir(ctx, "estado"); const teles = (r.teles || []).join(", ");
      const cola = teles ? ` Teles conectadas: ${teles}.` : " No hay teles conectadas a Mochi Tube.";
      if (r.donde === "enviando") return `Mandando el video a ${r.tele}…`;
      if (r.donde !== "tele" && r.donde !== "celular") return "No hay ningún video abierto en Mochi Tube." + cola;
      if (r.donde === "tele" && r.conexion === false) return `Se perdió la conexión con ${r.tele}.`;
      return `${r.sonando ? "Suena" : "En pausa"} en ${r.donde === "tele" ? r.tele : "el celular"}: «${r.titulo}»${r.canal ? " — " + r.canal : ""} · ${r.vivo ? "en vivo" : reloj(r.seg) + " de " + reloj(r.dura)}${r.sigue ? ` · después: «${r.sigue}»` : ""}.${cola}`;
    }
    case "tube_control": {
      const accion = String(a.accion || "");
      if (!["pausa", "seguir", "siguiente", "adelantar", "ir"].includes(accion)) throw new Error("Dime pausa, seguir, siguiente, adelantar o ir.");
      const args = { accion };
      if (accion === "adelantar" || accion === "ir") {
        const s = Math.round(Number(a.segundos));
        if (!Number.isFinite(s) || (accion === "adelantar" && s === 0)) throw new Error("Dime cuántos segundos.");
        args.segundos = accion === "ir" ? Math.max(0, Math.min(86400, s)) : Math.max(-3600, Math.min(3600, s));
      }
      return `Listo, en ${donde(await pedir(ctx, "control", args))}.`;
    }
    case "tube_cola": {
      if (a.video) return `Agregado a la cola, en ${donde(await pedir(ctx, "cola", { accion: "agregar", id: idDe(a.video), titulo: corto(a.titulo, 90), canal: corto(a.canal, 40) }))}.`;
      const l = (await pedir(ctx, "cola", { accion: "ver" })).cola || [];
      return l.length ? l.map((v, i) => `${i + 1}. ${v.titulo || v.id} · id: ${v.id}`).join("\n") : "La cola está vacía.";
    }
    case "tube_a_la_tele": {
      const accion = String(a.accion || "");
      if (!["enviar", "traer", "soltar"].includes(accion)) throw new Error("Dime enviar, traer o soltar.");
      const args = { accion };
      if (accion === "enviar") {
        if (a.video) args.id = idDe(a.video);
        if (a.segundos) args.segundos = Math.max(0, Math.min(86400, Math.round(Number(a.segundos)) || 0));
        if (a.tele) args.tele = corto(a.tele, 40);
      }
      const r = await pedir(ctx, "tele", args);
      return accion === "enviar" ? `Mandándolo a ${r.tele}. Mira tube_estado en unos segundos para confirmar que suena.` : accion === "traer" ? "Trayéndolo al celular." : "Tele suelta.";
    }
    case "buscar_videos": {
      const r = await buscarVideos(ctx, a.texto, lim(a.limite, 6));
      return r.length ? r.map((v, i) => `${i + 1}. ${v.title} — ${v.canal}${v.duracion ? " · " + v.duracion : ""}${v.vistas ? " · " + v.vistas : ""}${v.publicado ? " · " + v.publicado : ""} · id: ${v.id}`).join("\n") : "No encontré videos.";
    }
    case "abrir_video": {
      const v = String(a.video || "").trim();
      const m = v.match(/(?:v=|youtu\.be\/|shorts\/|live\/|embed\/)([A-Za-z0-9_-]{11})/) || v.match(/^([A-Za-z0-9_-]{11})$/);
      if (!m) throw new Error("Eso no parece un video de YouTube.");
      await ctx.pedir("abrir", { url: "https://www.youtube.com/watch?v=" + m[1], app: "mochitube" });
      return "Abriendo el video en el celular.";
    }
  }
  return undefined;
}
