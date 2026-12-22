// Módulo Mochy Music. Todo lo que depende de cómo está hecha Mochy (rutas de su control remoto,
// campos de sus respuestas y tablas de su base de datos) vive aquí, en el Worker: si Mochy cambia,
// se arregla este archivo y se publica solo, sin reinstalar la app del celular.
// El celular solo firma y reenvía las llamadas (op «http») y lee la copia de la biblioteca (op «sql»).
import { buscarCanciones, buscarArtista, topDeArtista } from "./ytmusic.js";
import { mmss, artistas, linea, listado, lim } from "../texto.js";

const CANCIONES = { type: "array", items: { type: "string" }, minItems: 1, maxItems: 200,
  description: "Ids de canciones (los 'id:' que devuelven las otras herramientas), en el orden en que deben sonar." };
const leer = { readOnlyHint: true };

export const herramientas = [
  { name: "que_suena", title: "Qué suena ahora",
    description: "Dice qué está sonando en Mochy Music: canción, artista, álbum, minuto actual y duración, si está en pausa, volumen, aleatorio/repetir, si tiene 'me gusta' y las próximas canciones de la cola. Úsala antes de responder sobre la música actual o para contar datos de la canción.",
    inputSchema: { type: "object", properties: {} }, annotations: leer },
  { name: "ver_cola", title: "Ver la cola",
    description: "Lista la cola completa (la playlist que se está reproduciendo) con la posición de cada canción, cuál suena y cuánto dura en total y lo que queda.",
    inputSchema: { type: "object", properties: {} }, annotations: leer },
  { name: "control", title: "Controlar la reproducción",
    description: "Botones del reproductor. accion: pausar, reanudar, alternar (play/pausa), siguiente, anterior, ir_a (valor = segundo de la canción), volumen (valor 0-100), subir_volumen, bajar_volumen, aleatorio (valor true/false), repetir (valor 'no', 'todo' o 'una'), me_gusta (valor true/false), radio (arma una radio con canciones parecidas a la actual), dormir (valor = minutos, 'fin_de_cancion' o 'cancelar'), abrir (muestra el reproductor en pantalla).",
    inputSchema: { type: "object", required: ["accion"], properties: {
      accion: { type: "string", enum: ["pausar", "reanudar", "alternar", "siguiente", "anterior", "ir_a", "volumen", "subir_volumen", "bajar_volumen", "aleatorio", "repetir", "me_gusta", "radio", "dormir", "abrir"] },
      valor: { description: "Según la acción: número, true/false o texto." } } } },
  { name: "buscar_canciones", title: "Buscar canciones",
    description: "Busca canciones en YouTube Music (todo el catálogo, no solo la biblioteca). Devuelve ids para reproducir. Para 'la más popular de X' es mejor canciones_top_artista.",
    inputSchema: { type: "object", required: ["texto"], properties: {
      texto: { type: "string", description: "Qué buscar: título, artista o ambos." },
      limite: { type: "integer", minimum: 1, maximum: 20, default: 8 } } }, annotations: leer },
  { name: "canciones_top_artista", title: "Canciones más populares de un artista",
    description: "Las canciones más populares de un artista según YouTube Music, ya ordenadas por popularidad.",
    inputSchema: { type: "object", required: ["artista"], properties: {
      artista: { type: "string" }, limite: { type: "integer", minimum: 1, maximum: 50, default: 10 } } }, annotations: leer },
  { name: "reproducir", title: "Reproducir ahora",
    description: "Reemplaza la cola por estas canciones y empieza a sonar. Truco: para no dejar a Nacho esperando, pon primero una sola canción (la más obvia) y después completa con poner_a_continuacion o agregar_al_final mientras suena.",
    inputSchema: { type: "object", required: ["canciones"], properties: {
      canciones: CANCIONES, empezar_en: { type: "integer", minimum: 1, default: 1, description: "Posición (desde 1) por la que parte." },
      titulo: { type: "string", description: "Nombre que verá la cola, por ejemplo 'Lo mejor de Ado'." } } } },
  { name: "poner_a_continuacion", title: "Poner a continuación",
    description: "Mete canciones para que suenen justo después de la actual, en este orden.",
    inputSchema: { type: "object", required: ["canciones"], properties: { canciones: CANCIONES } } },
  { name: "agregar_al_final", title: "Agregar al final de la cola",
    description: "Agrega canciones al final de la cola, sin cortar lo que suena.",
    inputSchema: { type: "object", required: ["canciones"], properties: { canciones: CANCIONES } } },
  { name: "saltar_a", title: "Saltar a una canción de la cola",
    description: "Hace sonar la canción que está en esa posición de la cola (ver_cola da las posiciones, desde 1).",
    inputSchema: { type: "object", required: ["posicion"], properties: { posicion: { type: "integer", minimum: 1 } } } },
  { name: "quitar_de_cola", title: "Quitar de la cola",
    description: "Saca de la cola la canción en esa posición (desde 1). La que está sonando no se puede quitar.",
    inputSchema: { type: "object", required: ["posicion"], properties: { posicion: { type: "integer", minimum: 1 } } } },
  { name: "mis_favoritas", title: "Mis favoritas",
    description: "Canciones con 'me gusta' en la biblioteca de Nacho, las más recientes primero. Puede filtrar por artista. Es la fuente principal de 'lo que me gusta'.",
    inputSchema: { type: "object", properties: { artista: { type: "string" }, limite: { type: "integer", minimum: 1, maximum: 200, default: 30 } } }, annotations: leer },
  { name: "mas_escuchadas", title: "Las que más escucho",
    description: "Las canciones que Nacho más ha escuchado (por número de reproducciones), en total o en los últimos N días. Puede filtrar por artista. Sirve para 'mi favorita de X' o 'ponme lo que más escucho'.",
    inputSchema: { type: "object", properties: { artista: { type: "string" }, dias: { type: "integer", minimum: 1, description: "Solo los últimos N días; sin esto, desde siempre." },
      limite: { type: "integer", minimum: 1, maximum: 200, default: 20 } } }, annotations: leer },
  { name: "artistas_favoritos", title: "Mis artistas favoritos",
    description: "Los artistas que Nacho más escucha, con cuántas reproducciones y cuántas canciones con 'me gusta' tiene de cada uno.",
    inputSchema: { type: "object", properties: { dias: { type: "integer", minimum: 1 }, limite: { type: "integer", minimum: 1, maximum: 100, default: 15 } } }, annotations: leer },
  { name: "mis_playlists", title: "Mis playlists",
    description: "Las playlists de la biblioteca de Nacho, con cuántas canciones tiene cada una.",
    inputSchema: { type: "object", properties: {} }, annotations: leer },
  { name: "canciones_de_playlist", title: "Canciones de una playlist",
    description: "Las canciones de una playlist de la biblioteca, en su orden. Acepta el nombre (o parte) o el id.",
    inputSchema: { type: "object", required: ["playlist"], properties: { playlist: { type: "string" }, limite: { type: "integer", minimum: 1, maximum: 500, default: 100 } } }, annotations: leer },
  { name: "historial", title: "Historial",
    description: "Lo último que escuchó Nacho, lo más reciente primero, con fecha y hora (hora de Chile).",
    inputSchema: { type: "object", properties: { limite: { type: "integer", minimum: 1, maximum: 200, default: 25 } } }, annotations: leer },
  { name: "buscar_en_mi_biblioteca", title: "Buscar en mi biblioteca",
    description: "Busca por título, artista o álbum dentro de la biblioteca de Nacho (canciones que guardó, le gustaron o escuchó).",
    inputSchema: { type: "object", required: ["texto"], properties: { texto: { type: "string" }, limite: { type: "integer", minimum: 1, maximum: 100, default: 20 } } }, annotations: leer },
];

export const instrucciones = "Mochy Music (celular; en la tele, musica_tele con los mismos ids): para 'ponme algo que me guste' cruza mis_favoritas y mas_escuchadas; para 'mi favorita de X' usa mas_escuchadas con artista; " +
  "para 'lo más popular de X' usa canciones_top_artista. Pon una canción al tiro con reproducir y completa la cola después, mientras suena. " +
  "Para contar curiosidades de la canción, mira que_suena y busca el resto en internet.";

// ---------- llamadas al control remoto de Mochy (las firma el celular) ----------
async function http(ctx, metodo, ruta, cuerpo) {
  const r = await ctx.pedir("http", { app: "mochy", method: metodo, path: ruta, body: cuerpo == null ? null : JSON.stringify(cuerpo) });
  if (r.status === 403) throw new Error("Mochy no deja controlarlo: en Mochy › Integración de dispositivos, activa el control remoto para Mochi Puente.");
  if (r.status === 409) throw new Error("Mochy Music no está abierta en el celular y no se pudo abrir sola.");
  if (r.status === 401) throw new Error("Mochy ya no reconoce a Mochi Puente: vuelve a vincularlo.");
  if (r.status < 200 || r.status >= 300) throw new Error("Mochy respondió " + r.status + (r.text ? ": " + String(r.text).slice(0, 120) : ""));
  try { return r.text ? JSON.parse(r.text) : {}; } catch { return {}; }
}

// ---------- la biblioteca: consultas SQL sobre la copia que el celular le pide a Mochy ----------
const COLS = "s.id AS id, s.title AS title, s.duration AS duration, s.thumbnailUrl AS thumb, s.albumId AS albumId, s.albumName AS albumName";
const FILTRO_ARTISTA = "s.id IN (SELECT m.songId FROM song_artist_map m JOIN artist a ON a.id = m.artistId WHERE a.name LIKE ?)";

async function sql(ctx, consulta, args = []) {
  const r = await ctx.pedir("sql", { app: "mochy", sql: consulta, args: args.map((x) => (x == null ? null : String(x))) });
  return (r.rows || []).map((fila) => Object.fromEntries(r.columns.map((c, i) => [c, fila[i]])));
}

// filas de canciones → formato de Mochy, con sus artistas
async function conArtistas(ctx, filas) {
  if (!filas.length) return [];
  const ids = [...new Set(filas.map((f) => f.id))];
  const marcas = ids.map(() => "?").join(",");
  const arts = await sql(ctx, `SELECT m.songId AS songId, a.id AS id, a.name AS name FROM song_artist_map m JOIN artist a ON a.id = m.artistId WHERE m.songId IN (${marcas}) ORDER BY m.songId, m.position`, ids);
  const por = new Map();
  for (const a of arts) { if (!por.has(a.songId)) por.set(a.songId, []); por.get(a.songId).push({ id: a.id, name: a.name }); }
  return filas.map((f) => {
    const c = { id: f.id, title: f.title || "", duration: f.duration == null ? -1 : Number(f.duration), thumbnailUrl: f.thumb || null,
      explicit: false, artists: por.get(f.id) || [] };
    if (f.albumId) c.album = { id: f.albumId, title: f.albumName || "" };
    if (f.plays != null) c.plays = Number(f.plays);
    if (f.ms != null) c.minutes = Math.round(Number(f.ms) / 60000);
    if (f.at != null) c.at = Number(f.at);
    return c;
  });
}

const desde = (dias) => { const d = parseInt(dias, 10); return d > 0 ? Date.now() - d * 86_400_000 : 0; };

// 1.7: canciones de los gustos de Nacho (favoritas y más escuchadas, mezcladas), para el parlante. Con artista, solo de ese.
export async function gustos(ctx, { artista = null, limite = 40, dias = 90 } = {}) {
  const filtro = artista ? " AND " + FILTRO_ARTISTA : "";
  const args = artista ? ["%" + artista + "%"] : [];
  const n = Math.max(5, Math.min(80, parseInt(limite, 10) || 40));
  const fav = await sql(ctx, `SELECT ${COLS} FROM song s WHERE s.liked = 1${filtro} ORDER BY RANDOM() LIMIT ${n}`, args);
  const top = await sql(ctx, `SELECT ${COLS}, e.plays AS plays FROM
    (SELECT songId, COUNT(*) AS plays FROM event WHERE timestamp >= ${desde(dias)} GROUP BY songId) e
    JOIN song s ON s.id = e.songId WHERE 1 = 1${filtro} ORDER BY e.plays DESC LIMIT ${n}`, args);
  // intercaladas (una favorita, una de las más escuchadas…) y sin repetir
  const vistas = new Set(), filas = [];
  for (let i = 0; filas.length < n && (i < fav.length || i < top.length); i++)
    for (const f of [fav[i], top[i]]) if (f && !vistas.has(f.id) && filas.length < n) { vistas.add(f.id); filas.push(f); }
  const songs = await conArtistas(ctx, filas);
  await ctx.recordar(songs);
  return songs;
}

// ---------- cada herramienta ----------
export async function usar(nombre, a, ctx) {
  switch (nombre) {
    case "que_suena": {
      const d = await http(ctx, "GET", "/now");
      if (!d.song) return "No hay nada cargado en Mochy Music.";
      const c = d.song;
      const t = [
        `${d.playing ? "Sonando" : "En pausa"}: ${c.title} — ${artistas(c)}${c.album && c.album.title ? " (álbum " + c.album.title + ")" : ""}`,
        `Minuto ${mmss(d.position / 1000)} de ${mmss(d.duration / 1000)} · volumen ${Math.round((d.volume ?? 0) * 100)}%` +
          ` · aleatorio ${d.shuffle ? "sí" : "no"} · repetir ${["no", "una", "todo"][d.repeat] || "no"}${d.liked ? " · tiene me gusta" : ""}`,
        `Posición en la cola: ${(d.index ?? 0) + 1} · id: ${c.id}`,
      ];
      // cada próxima viene como { index, song }
      const prox = (d.upNext || []).map((x) => (x && x.song ? x.song : x)).filter((x) => x && x.id).slice(0, 5);
      if (prox.length) t.push("Después vienen:\n" + listado(prox));
      await ctx.recordar([c, ...prox]);
      return t.join("\n");
    }
    case "ver_cola": {
      const d = await http(ctx, "GET", "/playback");
      const songs = d.songs || [];
      if (!songs.length) return "La cola está vacía.";
      const actual = d.index ?? d.queueIndex ?? 0;
      const total = songs.reduce((s, c) => s + Math.max(0, c.duration || 0), 0);
      const queda = songs.slice(actual + 1).reduce((s, c) => s + Math.max(0, c.duration || 0), 0) + Math.max(0, ((d.duration || 0) - (d.position || 0)) / 1000);
      await ctx.recordar(songs);
      return `${songs.length} canciones · duración total ${mmss(total)} · queda ${mmss(queda)}\n` +
        songs.map((c, i) => (i === actual ? "▶ " : "") + linea(c, i + 1)).join("\n");
    }
    case "control": {
      const acc = a.accion, v = a.valor;
      const mapa = { pausar: "pause", reanudar: "play", alternar: "toggle", siguiente: "next", anterior: "previous",
        subir_volumen: "volume_up", bajar_volumen: "volume_down", radio: "radio", abrir: "open" };
      const si = (x) => x !== false && x !== "false" && x !== "no";
      let cuerpo;
      if (mapa[acc]) cuerpo = { action: mapa[acc] };
      else if (acc === "ir_a") cuerpo = { action: "seek", position: Math.max(0, Math.round(Number(v) * 1000)) };
      else if (acc === "volumen") cuerpo = { action: "volume", value: Math.max(0, Math.min(100, Number(v))) / 100 };
      else if (acc === "aleatorio") cuerpo = { action: "shuffle", value: si(v) };
      else if (acc === "repetir") cuerpo = { action: "repeat", value: { no: 0, una: 1, todo: 2 }[String(v)] ?? 0 };
      else if (acc === "me_gusta") cuerpo = { action: "like", value: si(v) };
      else if (acc === "dormir") cuerpo = { action: "sleep_timer", value: v === "cancelar" ? { clear: true } : v === "fin_de_cancion" ? { endOfSong: true } : { seconds: Math.round(Number(v) * 60) } };
      else throw new Error("Acción desconocida: " + acc);
      await http(ctx, "POST", "/control", cuerpo);
      return "Listo: " + acc + (v != null ? " (" + v + ")" : "") + ".";
    }
    case "buscar_canciones": {
      const r = await buscarCanciones(ctx, a.texto, lim(a.limite, 8));
      await ctx.recordar(r);
      return r.length ? listado(r) : "No encontré canciones para «" + a.texto + "».";
    }
    case "canciones_top_artista": {
      const art = await buscarArtista(ctx, a.artista);
      if (!art) return "No encontré al artista «" + a.artista + "» en YouTube Music.";
      const r = await topDeArtista(ctx, art.id, lim(a.limite, 10));
      await ctx.recordar(r);
      return `Más populares de ${art.name}:\n` + listado(r);
    }
    case "reproducir": case "poner_a_continuacion": case "agregar_al_final": {
      const songs = await ctx.resolver(a.canciones || []);
      if (!songs.length) throw new Error("Faltan canciones.");
      if (nombre === "reproducir") {
        const idx = Math.max(0, Math.min(songs.length - 1, (parseInt(a.empezar_en, 10) || 1) - 1));
        await http(ctx, "POST", "/play", { songs, index: idx, title: a.titulo || "" });
        return `Sonando: ${songs[idx].title || songs[idx].id}${songs.length > 1 ? ` (cola de ${songs.length})` : ""}.`;
      }
      await http(ctx, "POST", nombre === "poner_a_continuacion" ? "/next" : "/queue", { songs });
      return `Agregué ${songs.length} ${songs.length === 1 ? "canción" : "canciones"} ${nombre === "poner_a_continuacion" ? "a continuación" : "al final de la cola"}.`;
    }
    case "saltar_a": await http(ctx, "POST", "/jump", { index: a.posicion - 1 }); return "Saltando a la posición " + a.posicion + ".";
    case "quitar_de_cola": await http(ctx, "POST", "/remove", { index: a.posicion - 1 }); return "Quité la posición " + a.posicion + ".";

    case "mis_favoritas": {
      const filtro = a.artista ? " AND " + FILTRO_ARTISTA : "";
      const filas = await sql(ctx, `SELECT ${COLS} FROM song s WHERE s.liked = 1${filtro} ORDER BY s.likedDate DESC LIMIT ${lim(a.limite, 30)}`,
        a.artista ? ["%" + a.artista + "%"] : []);
      const songs = await conArtistas(ctx, filas);
      await ctx.recordar(songs);
      return songs.length ? listado(songs) : a.artista ? `No tienes canciones de «${a.artista}» con me gusta.` : "No tienes canciones con me gusta.";
    }
    case "mas_escuchadas": {
      const filtro = a.artista ? " AND " + FILTRO_ARTISTA : "";
      const filas = await sql(ctx, `SELECT ${COLS}, e.plays AS plays, e.ms AS ms FROM
        (SELECT songId, COUNT(*) AS plays, SUM(playTime) AS ms FROM event WHERE timestamp >= ${desde(a.dias)} GROUP BY songId) e
        JOIN song s ON s.id = e.songId WHERE 1 = 1${filtro} ORDER BY e.plays DESC, e.ms DESC LIMIT ${lim(a.limite, 20)}`,
        a.artista ? ["%" + a.artista + "%"] : []);
      const songs = await conArtistas(ctx, filas);
      await ctx.recordar(songs);
      return songs.length ? listado(songs) : "Todavía no hay reproducciones" + (a.artista ? " de «" + a.artista + "»" : "") + ".";
    }
    case "artistas_favoritos": {
      const filas = await sql(ctx, `SELECT a.name AS name, COUNT(*) AS plays,
        (SELECT COUNT(*) FROM song_artist_map m2 JOIN song s2 ON s2.id = m2.songId WHERE m2.artistId = a.id AND s2.liked = 1) AS liked
        FROM event e JOIN song_artist_map m ON m.songId = e.songId AND m.position = 0 JOIN artist a ON a.id = m.artistId
        WHERE e.timestamp >= ${desde(a.dias)} GROUP BY a.id ORDER BY plays DESC LIMIT ${lim(a.limite, 15)}`);
      return filas.length ? filas.map((x, i) => `${i + 1}. ${x.name} · ${x.plays} ${x.plays == 1 ? "reproducción" : "reproducciones"} · ${x.liked} con me gusta`).join("\n") : "Todavía no hay historial.";
    }
    case "mis_playlists": {
      const filas = await sql(ctx, "SELECT p.id AS id, p.name AS name, (SELECT COUNT(*) FROM playlist_song_map m WHERE m.playlistId = p.id) AS count FROM playlist p ORDER BY p.name COLLATE NOCASE");
      return filas.length ? filas.map((p, i) => `${i + 1}. ${p.name} · ${p.count} canciones · id: ${p.id}`).join("\n") : "No hay playlists.";
    }
    case "canciones_de_playlist": {
      const pl = (await sql(ctx, "SELECT id, name FROM playlist WHERE id = ? OR name LIKE ? ORDER BY (id = ?) DESC, length(name) LIMIT 1",
        [String(a.playlist), "%" + a.playlist + "%", String(a.playlist)]))[0];
      if (!pl) return "No encontré la playlist «" + a.playlist + "».";
      const filas = await sql(ctx, `SELECT ${COLS} FROM playlist_song_map p JOIN song s ON s.id = p.songId WHERE p.playlistId = ? ORDER BY p.position LIMIT ${lim(a.limite, 100)}`, [pl.id]);
      const songs = await conArtistas(ctx, filas);
      await ctx.recordar(songs);
      return `Playlist «${pl.name}»:\n` + listado(songs);
    }
    case "historial": {
      const filas = await sql(ctx, `SELECT ${COLS}, e.timestamp AS at FROM event e JOIN song s ON s.id = e.songId ORDER BY e.timestamp DESC LIMIT ${lim(a.limite, 25)}`);
      const songs = await conArtistas(ctx, filas);
      await ctx.recordar(songs);
      return songs.length ? songs.map((c, i) => `${i + 1}. ${new Date(c.at).toLocaleString("es-CL", { timeZone: "America/Santiago" })} — ${linea(c)}`).join("\n") : "El historial está vacío.";
    }
    case "buscar_en_mi_biblioteca": {
      const q = "%" + a.texto + "%";
      const filas = await sql(ctx, `SELECT ${COLS} FROM song s WHERE (s.title LIKE ? OR s.albumName LIKE ? OR ${FILTRO_ARTISTA})
        AND (s.liked = 1 OR s.inLibrary IS NOT NULL OR s.totalPlayTime > 0) ORDER BY s.liked DESC, s.totalPlayTime DESC LIMIT ${lim(a.limite, 20)}`, [q, q, q]);
      const songs = await conArtistas(ctx, filas);
      await ctx.recordar(songs);
      return songs.length ? listado(songs) : "No encontré «" + a.texto + "» en tu biblioteca.";
    }
  }
  return undefined;
}
