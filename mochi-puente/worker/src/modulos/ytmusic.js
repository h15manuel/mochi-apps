// Búsquedas en YouTube Music y YouTube sin cuenta (la API interna que usan las mismas páginas).
// Se recorre la respuesta entera buscando los «renderers» que importan, para que un cambio de
// estructura de Google no rompa todo de golpe.

const MUSICA = "https://music.youtube.com/youtubei/v1/";
const YT = "https://www.youtube.com/youtubei/v1/";
const CLIENTE_MUSICA = { clientName: "WEB_REMIX", clientVersion: "1.20251201.01.00", hl: "es-419", gl: "CL" };
const CLIENTE_YT = { clientName: "WEB", clientVersion: "2.20251201.01.00", hl: "es-419", gl: "CL" };
const FILTRO_CANCIONES = "EgWKAQIIAWoMEA4QChADEAQQCRAF";
const FILTRO_ARTISTAS = "EgWKAQIgAWoMEA4QChADEAQQCRAF";
const FILTRO_VIDEOS = "EgIQAQ%3D%3D";
const NAVEGADOR = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36";

// 1.11: YouTube responde 403 a Cloudflare, así que la búsqueda la hace el celular (op «youtube», BusquedaYt.java: solo
// estas rutas, con cada dato revisado). Si el celular no puede, se intenta directo desde aquí.
async function pedir(ctx, base, cliente, ruta, datos) {
  let falla;
  try {
    const r = await ctx.pedir("youtube", { sitio: base === MUSICA ? "musica" : "youtube", ruta, version: cliente.clientVersion, ...datos });
    if (r && r.gz) return await descomprimir(r.gz);
    falla = new Error("El celular no devolvió la búsqueda");
  } catch (e) { falla = e; }
  try { return await directo(base, cliente, ruta, datos); }
  catch { throw falla; }   // el motivo del celular es el que sirve
}

async function descomprimir(b64) {
  const bytes = Uint8Array.from(atob(b64), (c) => c.charCodeAt(0));
  return new Response(new Blob([bytes]).stream().pipeThrough(new DecompressionStream("gzip"))).json();
}

async function directo(base, cliente, ruta, datos) {
  const cuerpo = ruta === "next" ? { ...datos, playlistId: "RDAMVM" + datos.videoId, isAudioOnly: true } : datos;
  const origen = base === MUSICA ? "https://music.youtube.com" : "https://www.youtube.com";
  const r = await fetch(base + ruta + "?prettyPrint=false", {
    method: "POST",
    headers: { "content-type": "application/json", origin: origen, referer: origen + "/", "user-agent": NAVEGADOR,
      "x-youtube-client-name": base === MUSICA ? "67" : "1", "x-youtube-client-version": cliente.clientVersion },
    body: JSON.stringify({ context: { client: cliente }, ...cuerpo }),
  });
  if (!r.ok) throw new Error("YouTube respondió " + r.status);
  return r.json();
}

function* recorrer(o, clave) {
  if (!o || typeof o !== "object") return;
  if (Array.isArray(o)) { for (const x of o) yield* recorrer(x, clave); return; }
  for (const [k, v] of Object.entries(o)) {
    if (k === clave) yield v;
    else yield* recorrer(v, clave);
  }
}
const primero = (o, clave) => { for (const v of recorrer(o, clave)) return v; return undefined; };
const tipoPagina = (run) => run && run.navigationEndpoint && run.navigationEndpoint.browseEndpoint &&
  run.navigationEndpoint.browseEndpoint.browseEndpointContextSupportedConfigs &&
  run.navigationEndpoint.browseEndpoint.browseEndpointContextSupportedConfigs.browseEndpointContextMusicConfig &&
  run.navigationEndpoint.browseEndpoint.browseEndpointContextSupportedConfigs.browseEndpointContextMusicConfig.pageType;
const segundos = (t) => {
  if (!t || !/^\d+(:\d{2}){1,2}$/.test(t)) return -1;
  return t.split(":").reduce((s, x) => s * 60 + parseInt(x, 10), 0);
};
const RELLENO = new Set(["Canción", "Song", "Video", "Vídeo", "•", " • "]);

// una fila de canción de YouTube Music, en el formato que entiende Mochy Music
function cancion(r) {
  const id = (r.playlistItemData && r.playlistItemData.videoId) || primero(r.overlay, "videoId") || primero(r.flexColumns, "videoId");
  if (!id) return null;
  const cols = (r.flexColumns || []).map((c) => ((c.musicResponsiveListItemFlexColumnRenderer || {}).text || {}).runs || []);
  const todas = cols.flat().concat(((r.fixedColumns || []).map((c) => ((c.musicResponsiveListItemFixedColumnRenderer || {}).text || {}).runs || [])).flat());
  const artists = [];
  let album = null;
  for (const run of cols.slice(1).flat()) {
    const t = tipoPagina(run);
    if (t === "MUSIC_PAGE_TYPE_ARTIST" || t === "MUSIC_PAGE_TYPE_USER_CHANNEL") artists.push({ id: run.navigationEndpoint.browseEndpoint.browseId, name: run.text });
    else if (t === "MUSIC_PAGE_TYPE_ALBUM") album = { id: run.navigationEndpoint.browseEndpoint.browseId, title: run.text };
  }
  if (!artists.length && cols[1] && cols[1][0] && !RELLENO.has(cols[1][0].text)) artists.push({ id: null, name: cols[1][0].text });
  let duration = -1;
  for (const run of todas) { const s = segundos((run.text || "").trim()); if (s > 0) duration = s; }
  const miniaturas = primero(r.thumbnail, "thumbnails") || [];
  return { id, title: (cols[0] && cols[0][0] && cols[0][0].text) || "", duration, artists, album,
    thumbnailUrl: miniaturas.length ? miniaturas[miniaturas.length - 1].url : null, explicit: false };
}

function canciones(respuesta, limite) {
  const vistos = new Set(), out = [];
  for (const r of recorrer(respuesta, "musicResponsiveListItemRenderer")) {
    const c = cancion(r);
    if (c && !vistos.has(c.id)) { vistos.add(c.id); out.push(c); if (out.length >= limite) break; }
  }
  return out;
}

export async function buscarCanciones(ctx, texto, limite = 8) {
  return canciones(await pedir(ctx, MUSICA, CLIENTE_MUSICA, "search", { query: String(texto).slice(0, 200), params: FILTRO_CANCIONES }), limite);
}

export async function buscarArtista(ctx, nombre) {
  const r = await pedir(ctx, MUSICA, CLIENTE_MUSICA, "search", { query: String(nombre).slice(0, 200), params: FILTRO_ARTISTAS });
  for (const fila of recorrer(r, "musicResponsiveListItemRenderer")) {
    const b = fila.navigationEndpoint && fila.navigationEndpoint.browseEndpoint;
    if (b && b.browseId && b.browseId.startsWith("UC")) {
      const runs = (((fila.flexColumns || [])[0] || {}).musicResponsiveListItemFlexColumnRenderer || {}).text;
      return { id: b.browseId, name: (runs && runs.runs && runs.runs[0] && runs.runs[0].text) || nombre };
    }
  }
  return null;
}

export async function topDeArtista(ctx, idArtista, limite = 10) {
  const pagina = await pedir(ctx, MUSICA, CLIENTE_MUSICA, "browse", { browseId: idArtista });
  // la primera repisa de canciones de la página del artista son sus más populares
  const repisa = primero(pagina, "musicShelfRenderer");
  let lista = repisa ? canciones(repisa, limite) : canciones(pagina, limite);
  const mas = repisa && primero(repisa.bottomEndpoint || repisa.title, "browseId");
  if (lista.length < limite && mas) {
    try {
      const completa = canciones(await pedir(ctx, MUSICA, CLIENTE_MUSICA, "browse", { browseId: mas }), limite);
      if (completa.length > lista.length) lista = completa;
    } catch { /* se queda con las de la página */ }
  }
  return lista;
}

// 1.7: la «radio» de YouTube Music a partir de una canción (canciones parecidas, ~50), sin cuenta. Para el parlante.
export async function radio(ctx, idCancion, limite = 50) {
  const r = await pedir(ctx, MUSICA, CLIENTE_MUSICA, "next", { videoId: String(idCancion) });
  const vistos = new Set(), out = [];
  for (const v of recorrer(r, "playlistPanelVideoRenderer")) {
    if (!v.videoId || vistos.has(v.videoId)) continue;
    vistos.add(v.videoId);
    const texto = (o) => ((o && o.runs) || []).map((x) => x.text).join("");
    const artistas = ((v.longBylineText && v.longBylineText.runs) || [])
      .filter((x) => { const t = tipoPagina(x); return t === "MUSIC_PAGE_TYPE_ARTIST" || t === "MUSIC_PAGE_TYPE_USER_CHANNEL"; })
      .map((x) => ({ id: x.navigationEndpoint.browseEndpoint.browseId, name: x.text }));
    if (!artistas.length) { const t = texto(v.longBylineText).split(" • ")[0]; if (t) artistas.push({ id: null, name: t }); }
    const mini = (v.thumbnail && v.thumbnail.thumbnails) || [];
    out.push({ id: v.videoId, title: texto(v.title), duration: segundos(texto(v.lengthText)), artists: artistas, album: null,
      thumbnailUrl: mini.length ? mini[mini.length - 1].url : null, explicit: false });
    if (out.length >= limite) break;
  }
  return out;
}

// videos de YouTube (para Mochi Tube)
export async function buscarVideos(ctx, texto, limite = 6) {
  const r = await pedir(ctx, YT, CLIENTE_YT, "search", { query: String(texto).slice(0, 200), params: decodeURIComponent(FILTRO_VIDEOS) });
  const out = [], vistos = new Set();
  for (const v of recorrer(r, "videoRenderer")) {
    if (!v.videoId || vistos.has(v.videoId)) continue;
    vistos.add(v.videoId);
    const texto = (x) => (x && (x.simpleText || (x.runs || []).map((y) => y.text).join(""))) || "";
    out.push({ id: v.videoId, title: texto(v.title), canal: texto(v.ownerText), duracion: texto(v.lengthText),
      vistas: texto(v.shortViewCountText || v.viewCountText), publicado: texto(v.publishedTimeText) });
    if (out.length >= limite) break;
  }
  return out;
}
