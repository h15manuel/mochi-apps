// Módulo Parlante (conector 1.8): el parlante JBL Charge 5 Wi-Fi de Nacho. Mochi Puente (celular) lo encuentra por su
// nombre en el Wi-Fi, saca el audio directo de cada canción (NewPipe: Opus 160 kbps) y le manda la cola a su
// Chromecast. El parlante toca solo: sus botones (volumen, pausa, siguiente) funcionan sin el celular. Las canciones
// salen de los gustos de Nacho en Mochy Music, de búsquedas de YouTube Music o de la radio de YouTube Music.
import { buscarCanciones, radio, topDeArtista, buscarArtista } from "./ytmusic.js";
import { gustos } from "./mochy.js";

const parlante = { parlante: { type: "string", description: "Nombre del parlante si hay más de uno. Por defecto el JBL Charge 5 Wi-Fi." } };
const ids = { type: "array", items: { type: "string", pattern: "^[A-Za-z0-9_-]{11}$" }, maxItems: 80,
  description: "Ids de canciones de YouTube Music (de buscar_canciones, mis_favoritas, mas_escuchadas, etc.). La primera suena al tiro." };
const leer = { readOnlyHint: true };

export const herramientas = [
  { name: "musica_parlante", title: "Música en el parlante",
    description: "Pone música en el parlante JBL (Chromecast): con ids de canciones o buscando por texto. La primera suena al tiro y el resto queda en la cola DEL PARLANTE (sigue solo aunque el celular se vaya; sus botones funcionan). Si son pocas canciones, sigue con la radio de YouTube Music de la primera (radio=false para no). Usar solo si Nacho dice 'en el parlante' o 'en el JBL'.",
    inputSchema: { type: "object", properties: { canciones: ids, buscar: { type: "string", description: "Qué buscar si no hay ids (título, artista)." },
      empezar_en: { type: "integer", minimum: 1, description: "Posición de la que empieza (1 = primera)." },
      radio: { type: "boolean", description: "Seguir con canciones parecidas después (por defecto sí, si son menos de 30)." }, ...parlante } } },
  { name: "mezcla_parlante", title: "Mezcla con mis gustos en el parlante",
    description: "Arma una mezcla con los gustos de Nacho en Mochy Music (favoritas y más escuchadas, intercaladas) y la pone en el parlante; al final sigue con radio de cosas parecidas. Para 'pon música en el parlante', 'algo que me guste en el parlante'. Con artista, solo de ese artista (más sus populares).",
    inputSchema: { type: "object", properties: { artista: { type: "string" }, cantidad: { type: "integer", minimum: 5, maximum: 80, description: "Canciones (por defecto 40)." }, ...parlante } } },
  { name: "radio_parlante", title: "Radio en el parlante",
    description: "Pone en el parlante la radio de YouTube Music de una canción: ~50 canciones parecidas. Por id o buscando ('radio de Ado', 'algo como YOASOBI').",
    inputSchema: { type: "object", properties: { cancion: { type: "string", pattern: "^[A-Za-z0-9_-]{11}$" }, buscar: { type: "string" }, ...parlante } } },
  { name: "agregar_parlante", title: "Agregar a la cola del parlante",
    description: "Agrega canciones a la cola del parlante: al final, o como siguientes (siguiente=true). Si no suena nada, empieza a tocarlas.",
    inputSchema: { type: "object", properties: { canciones: { ...ids, maxItems: 15 }, siguiente: { type: "boolean" }, ...parlante }, required: ["canciones"] } },
  { name: "control_parlante", title: "Controlar el parlante",
    description: "Pausa, play, siguiente, anterior, detener, adelantar o retroceder (segundos), repetir (una, todo, no) o aleatorio, en el parlante.",
    inputSchema: { type: "object", properties: { accion: { type: "string", enum: ["pausa", "play", "siguiente", "anterior", "detener", "adelantar", "retroceder", "repetir_una", "repetir_todo", "repetir_no", "aleatorio"] },
      segundos: { type: "integer", minimum: 1, maximum: 600 }, ...parlante }, required: ["accion"] } },
  { name: "volumen_parlante", title: "Volumen del parlante",
    description: "Volumen del parlante: exacto (nivel 0-100), subir o bajar (cambio, por ejemplo +10 o -10) o silenciar (silencio=true/false).",
    inputSchema: { type: "object", properties: { nivel: { type: "integer", minimum: 0, maximum: 100 }, cambio: { type: "integer", minimum: -100, maximum: 100 },
      silencio: { type: "boolean" }, ...parlante } } },
  { name: "que_suena_parlante", title: "Qué suena en el parlante",
    description: "Qué está tocando el parlante: canción, artista, tiempo, volumen, las que vienen y cuántas quedan. También dice si está prendido y su IP.",
    inputSchema: { type: "object", properties: { ...parlante } }, annotations: leer },
  { name: "apagar_parlante", title: "Apagar la música del parlante",
    description: "Detiene la música y cierra el reproductor del parlante (el parlante queda prendido).",
    inputSchema: { type: "object", properties: { ...parlante } } },
  { name: "parlantes", title: "Parlantes y Chromecast de la casa",
    description: "Lista los parlantes y equipos Chromecast que el celular ve en el Wi-Fi (nombre, modelo e IP actual).",
    inputSchema: { type: "object", properties: {} }, annotations: leer },
];

export const instrucciones = "Parlante (JBL Charge 5 Wi-Fi): solo cuando Nacho dice 'en el parlante' o 'en el JBL', o cuando el parlante está sonando y pide pausa, volumen o siguiente sin decir dónde (míralo con que_suena_parlante). " +
  "Para 'pon música en el parlante' sin más, usa mezcla_parlante; para un artista o canción, musica_parlante (con radio después) o mezcla_parlante con artista; para 'algo parecido a X' o 'radio de X', radio_parlante. " +
  "La cola queda en el parlante y sigue sola ~5 h aunque Nacho salga; para cargar música el celular tiene que estar en el Wi-Fi de la casa (la cola completa tarda ~30 s en cargarse; la primera suena en segundos).";

const nombreDe = (a) => (a.parlante ? { nombre: String(a.parlante).slice(0, 60) } : {});
const artistas = (c) => (c.artists || []).map((x) => x.name).filter(Boolean).join(", ");
const paraParlante = (songs) => songs.filter((c) => c && c.id).map((c) => ({ id: c.id, title: c.title || "", artist: artistas(c), thumb: c.thumbnailUrl || "" }));

async function cargar(ctx, a, songs, empezar = 0) {
  if (!songs.length) throw new Error("No hay canciones para poner.");
  const r = await ctx.pedir("parlante", { accion: "cargar", canciones: paraParlante(songs).slice(0, 80), empezar, ...nombreDe(a) });
  const bajo = r.silencio ? " Ojo: el parlante está en SILENCIO; dile a Nacho o usa volumen_parlante con silencio=false."
    : (r.volumen === 0 ? " Ojo: el parlante está en volumen 0 % (no se escucha); dile a Nacho o súbelo con volumen_parlante." : "");
  // 1.11.1: solo se dice «Sonando» si el parlante lo confirmó
  const suena = !r.estado || r.estado === "PLAYING";
  return `${suena ? "Sonando" : "Cargando (todavía no confirma que suene; revisa con que_suena_parlante)"} en ${r.parlante || "el parlante"}: ${r.sonando || "?"}${r.artista ? " — " + r.artista : ""} (${r.formato || "?"}). ` +
    `Cola de ${r.en_cola} canciones en el parlante (se termina de cargar en ~30 s): sigue sola y sus botones funcionan.` + bajo;
}

async function conRadio(ctx, songs, max = 60) {
  if (!songs.length) return songs;
  const vistos = new Set(songs.map((c) => c.id));
  let extra = [];
  try { extra = await radio(ctx, songs[songs.length > 1 ? Math.floor(Math.random() * songs.length) : 0].id, 50); } catch { /* sin radio igual suena */ }
  return songs.concat(extra.filter((c) => !vistos.has(c.id))).slice(0, max);
}

export async function usar(nombre, a, ctx) {
  switch (nombre) {
    case "musica_parlante": {
      let songs = [];
      if (a.canciones && a.canciones.length) songs = await ctx.resolver(a.canciones);
      else if (a.buscar) songs = await buscarCanciones(ctx, a.buscar, 1);
      else throw new Error("Dime qué canciones (ids) o qué buscar.");
      if (!songs.length) throw new Error("No encontré esa canción.");
      if (a.radio !== false && songs.length < 30) songs = await conRadio(ctx, songs);
      await ctx.recordar(songs);
      return cargar(ctx, a, songs, Math.max(0, (parseInt(a.empezar_en, 10) || 1) - 1));
    }
    case "mezcla_parlante": {
      const n = Math.max(5, Math.min(80, parseInt(a.cantidad, 10) || 40));
      let songs = await gustos(ctx, { artista: a.artista || null, limite: n });
      if (a.artista && songs.length < n) {   // completa con las populares del artista
        try {
          const art = await buscarArtista(ctx, a.artista);
          if (art) { const vistos = new Set(songs.map((c) => c.id)); songs = songs.concat((await topDeArtista(ctx, art.id, 20)).filter((c) => !vistos.has(c.id))); }
        } catch { /* con lo que haya */ }
      }
      if (!songs.length) throw new Error(a.artista ? `No tienes canciones de «${a.artista}» en Mochy.` : "Mochy todavía no tiene favoritas ni historial.");
      songs = await conRadio(ctx, songs.slice(0, n), Math.min(80, n + 30));
      await ctx.recordar(songs);
      return cargar(ctx, a, songs);
    }
    case "radio_parlante": {
      let semilla = a.cancion;
      if (!semilla && a.buscar) semilla = ((await buscarCanciones(ctx, a.buscar, 1))[0] || {}).id;
      if (!semilla) throw new Error("Dime de qué canción (id) o qué buscar.");
      const songs = await radio(ctx, semilla, 50);
      if (!songs.length) throw new Error("YouTube Music no dio radio para esa canción.");
      await ctx.recordar(songs);
      return cargar(ctx, a, songs);
    }
    case "agregar_parlante": {
      const songs = await ctx.resolver(a.canciones || []);
      const r = await ctx.pedir("parlante", { accion: "agregar", canciones: paraParlante(songs), siguiente: !!a.siguiente, ...nombreDe(a) });
      return r.nueva ? `No sonaba nada: empecé con ${r.agregadas} canciones.` : `Agregué ${r.agregadas} ${r.siguiente ? "como siguientes" : "al final de la cola"} del parlante.`;
    }
    case "control_parlante": {
      await ctx.pedir("parlante", { accion: "control", que: a.accion, segundos: a.segundos, ...nombreDe(a) });
      const dicho = { pausa: "En pausa", play: "Sigue sonando", siguiente: "Siguiente canción", anterior: "Canción anterior", detener: "Detenido",
        adelantar: "Adelanté", retroceder: "Retrocedí", repetir_una: "Repite esta canción", repetir_todo: "Repite la cola", repetir_no: "Sin repetir", aleatorio: "Aleatorio" };
      return (dicho[a.accion] || "Listo") + " en el parlante.";
    }
    case "volumen_parlante": {
      if (a.nivel == null && a.cambio == null && a.silencio == null) throw new Error("Dime nivel, cambio o silencio.");
      const r = await ctx.pedir("parlante", { accion: "volumen", ...(a.nivel != null ? { nivel: a.nivel } : {}), ...(a.cambio != null ? { cambio: a.cambio } : {}),
        ...(a.silencio != null ? { silencio: !!a.silencio } : {}), ...nombreDe(a) });
      return a.silencio != null ? (a.silencio ? "Parlante en silencio." : "Parlante con sonido.") : `Volumen del parlante: ${r.volumen}%.`;
    }
    case "que_suena_parlante": {
      const r = await ctx.pedir("parlante", { accion: "estado", ...nombreDe(a) });
      const mmss = (s) => (s >= 0 ? Math.floor(s / 60) + ":" + String(Math.round(s % 60)).padStart(2, "0") : "?");
      const lineas = [`${r.parlante} (IP ${r.ip}) · volumen ${r.volumen ?? "?"}%${r.silencio ? " (silencio)" : ""}`];
      if (!r.app) lineas.push("No está tocando nada (sin app abierta).");
      else if (!r.titulo) lineas.push(`App abierta: ${r.app}${r.estado ? " · " + r.estado : ""}.`);
      else {
        lineas.push(`${r.estado === "PAUSED" ? "En pausa" : r.estado === "PLAYING" ? "Suena" : r.estado}: ${r.titulo}${r.artista ? " — " + r.artista : ""} (${mmss(r.posicion)} / ${mmss(r.duracion ?? -1)})`);
        if (r.siguientes && r.siguientes.length) lineas.push("Después: " + r.siguientes.join(" · "));
        lineas.push(`Quedan ${r.quedan ?? 0} en la cola.`);
      }
      return lineas.join("\n");
    }
    case "apagar_parlante":
      await ctx.pedir("parlante", { accion: "apagar", ...nombreDe(a) });
      return "Apagué la música del parlante.";
    case "parlantes": {
      const r = await ctx.pedir("parlante", { accion: "buscar" });
      const l = r.equipos || [];
      return l.length ? l.map((e) => `• ${e.nombre}${e.modelo ? " (" + e.modelo + ")" : ""} — ${e.ip}`).join("\n") : "No veo equipos Chromecast en el Wi-Fi.";
    }
  }
  return undefined;
}
