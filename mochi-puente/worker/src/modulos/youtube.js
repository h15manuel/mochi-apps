// Módulo Mochi Tube: busca videos de YouTube y le pide al celular abrir el enlace.
// El celular lo abre con Mochi Tube (la app elegida para los enlaces de YouTube).
import { buscarVideos } from "./ytmusic.js";
import { lim } from "../texto.js";

export const herramientas = [
  { name: "buscar_videos", title: "Buscar videos de YouTube",
    description: "Busca videos en YouTube (no música de Mochy): videos de creadores, tutoriales, trailers, etc. Devuelve ids para abrir con abrir_video (celular) o youtube_tele (tele).",
    inputSchema: { type: "object", required: ["texto"], properties: { texto: { type: "string" }, limite: { type: "integer", minimum: 1, maximum: 15, default: 6 } } },
    annotations: { readOnlyHint: true } },
  { name: "abrir_video", title: "Abrir un video en Mochi Tube",
    description: "Abre un video de YouTube en el CELULAR de Nacho, con Mochi Tube. Acepta el id del video (de buscar_videos) o un enlace de YouTube. Para la tele usa youtube_tele; para música, reproducir (Mochy Music).",
    inputSchema: { type: "object", required: ["video"], properties: { video: { type: "string", description: "Id de 11 caracteres o enlace de YouTube." } } } },
];

export const instrucciones = "Mochi Tube (celular): para videos de YouTube (no música) en el celular usa buscar_videos y abrir_video (dónde va un video: regla 4).";

export async function usar(nombre, a, ctx) {
  switch (nombre) {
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
