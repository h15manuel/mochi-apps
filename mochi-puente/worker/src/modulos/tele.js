// Módulo Mochi TV: Claude maneja las teles de Nacho (Mochi Hija). Dos caminos con la misma forma:
//  • directo (1.2): la tele está conectada sola a Cloudflare con un boleto firmado por Mochi TV (docs/PUENTE-DIRECTO.md).
//    Solo comandos: nada de teclas ni capturas por este camino.
//  • celular: Mochi Puente → Mochi TV → la tele, por Wi-Fi o Telegram (como antes). Respaldo cuando no hay directo.
import { buscarCanciones } from "./ytmusic.js";
import { lim } from "../texto.js";
import { videosCanalVarios, cuando, dato, AVISO_DATOS, terminos, calza } from "./tgcanal.js";
// Lista cerrada de uso diario: Mochi TV y la Hija la vuelven a revisar. Nunca claves, vincular, instalar ni ajustes.
import { mejorCanal, PROPS_ANIME, PROPS_CONTROL, argsAnime, argsControl, contarAnime, contarEstado, contarControl, listaSeries } from "./player.js";
const TECLAS = ["home", "back", "up", "down", "left", "right", "select", "volume_up", "volume_down", "mute", "play_pause", "media_next", "media_previous"];
const tele = { tele: { type: "string", description: "Nombre de la tele (de la herramienta teles). Si no se da, se usa la tele por defecto." } };
// lo que se puede pedir por el camino directo (la Hija lo vuelve a filtrar con PUENTE_DIRECTO_OK)
const APP_NOMBRE = { "tv.twitch.android.app": "Twitch", "tv.pluto.android": "Pluto TV", "org.smarttube.stable": "SmartTube",
  "com.mochi.tube": "Mochi Tube", "com.mochy.mochymusic": "Mochy Music", "com.tmplayer": "TMPlayer", "com.casita.player": "Mochi Play", "com.mochi.player": "Mochi Play",
  "com.kick.mobile": "Kick", "com.mochi.twitch.tele.twitch": "Twitch (navegador de Mochi)", "com.klevico.monet": "inicio (Monet)",
  "com.google.android.youtube.tv": "YouTube", "com.google.android.youtube.tvmusic": "YouTube Music" };
const ID_PLAYER = /^[cr][0-9a-f]{16}$/;
// lo que la Hija acepta para buscar en Mochi Play: letras, números, espacio y . & + -
const buscarPlayer = (b) => String(b || "").normalize("NFC").replace(/[^\p{L}\p{N} .&+-]/gu, " ").replace(/\s+/g, " ").trim().slice(0, 40);
const DIRECTO_OK = new Set(["state", "open", "open_kick", "open_url", "open_app", "apps", "pluto_find", "tmplayer", "player", "vol_pasos", "tv_on", "tv_off", "tv_volume", "media_volume", "brightness", "toggle", "resume_auto"]);
const YT_ID = /^[A-Za-z0-9_-]{11}$/;
const PLUTO_ID = /^[0-9a-f]{24}$/i;
// post de Telegram con número (igual que la Hija): t.me/<canal>/<n>, t.me/c/<id>/<n> o t.me/s/<canal>/<n>
const TG_POST = /^https:\/\/(?:t|telegram)\.me\/(?:c\/\d{1,20}|s\/[A-Za-z0-9_]{4,32}|[A-Za-z0-9_]{4,32})\/\d{1,12}\/?(?:\?[A-Za-z0-9_=&-]{0,60})?$/;
const leer = { readOnlyHint: true };

export const herramientas = [
  { name: "teles", title: "Ver las teles",
    description: "Lista las teles de Nacho: las conectadas directo al conector (y cuál es la por defecto) y las que maneja Mochi TV desde el celular. Úsala para saber el nombre exacto de una tele.",
    inputSchema: { type: "object", properties: {} }, annotations: leer },
  { name: "estado_tele", title: "Estado de una tele",
    description: "Cómo está una tele: qué directo o app tiene, si el automático de Twitch está activado, temperatura, memoria libre, la llave y la versión de Mochi Hija. Úsala antes de cambiar algo si no sabes qué está viendo Nacho.",
    inputSchema: { type: "object", properties: { ...tele } }, annotations: leer },
  { name: "captura_tele", title: "Captura de la tele",
    description: "Foto (JPEG) de lo que muestra la tele ahora. Solo por el camino del celular (Mochi TV); una tele conectada solo directo no manda capturas.",
    inputSchema: { type: "object", properties: { ...tele } }, annotations: leer },
  { name: "apps_tele", title: "Apps de la tele",
    description: "Apps instaladas en la tele, con nombre y paquete, para abrirlas con abrir_app_tele.",
    inputSchema: { type: "object", properties: { ...tele } }, annotations: leer },
  { name: "abrir_app_tele", title: "Abrir una app en la tele",
    description: "Abre una app instalada en la tele por su paquete (de apps_tele). Por el camino directo solo se abren las apps que Nacho permitió en Mochi TV. Para poner un video, música, un canal o un post, usa la herramienta de esa app (youtube_tele, musica_tele, twitch_tele, pluto_tele, telegram_tele…).",
    inputSchema: { type: "object", required: ["paquete"], properties: { ...tele, paquete: { type: "string", description: "Paquete Android, por ejemplo org.smarttube.stable." } } } },
  { name: "twitch_tele", title: "Canal de Twitch en la tele",
    description: "Abre un canal de Twitch en la tele (app de Twitch o el navegador de Mochi, según la tele) y revisa que el directo arranque.",
    inputSchema: { type: "object", required: ["canal"], properties: { ...tele, canal: { type: "string", description: "Nombre del canal, sin @." } } } },
  { name: "kick_tele", title: "Canal de Kick en la tele",
    description: "Abre un canal de Kick en la tele.",
    inputSchema: { type: "object", required: ["canal"], properties: { ...tele, canal: { type: "string", description: "Nombre del canal de Kick." } } } },
  { name: "youtube_tele", title: "YouTube en la tele (SmartTube)",
    description: "Pone YouTube en la tele con SmartTube (la tele no tiene la app oficial; si la tuviera y no hay SmartTube, usa esa). Tres formas: video (id de 11 caracteres o enlace: lo reproduce), buscar (abre los resultados de búsqueda) o buscar con primero=true (busca y reproduce el primer resultado). Para elegir un video exacto, busca antes con buscar_videos y pasa su id. Para música usa musica_tele.",
    inputSchema: { type: "object", properties: { ...tele,
      video: { type: "string", description: "Id de 11 caracteres o enlace de YouTube." },
      buscar: { type: "string", description: "Texto a buscar en YouTube (si no hay video)." },
      primero: { type: "boolean", default: false, description: "Con buscar: reproduce al tiro el primer resultado en vez de mostrar la lista." } } } },
  { name: "musica_tele", title: "Música en la tele (Mochi Tube)",
    description: "Reproduce una canción en la tele con Mochi Tube, con su letra en pantalla, y después siguen parecidas (enlace music.youtube.com/watch?v=<id>). Pasa cancion (un id de buscar_canciones, canciones_top_artista, mis_favoritas, etc.) o buscar (texto: se pone la primera canción que encuentre). Es para la tele; para el celular usa reproducir.",
    inputSchema: { type: "object", properties: { ...tele,
      cancion: { type: "string", description: "Id de 11 caracteres de la canción." },
      buscar: { type: "string", description: "Título y/o artista, si no hay id." } } } },
  { name: "buscar_pluto", title: "Buscar canales de Pluto TV",
    description: "Busca canales en vivo de Pluto TV por nombre (la lista de Chile) y devuelve su id para pluto_tele.",
    inputSchema: { type: "object", required: ["texto"], properties: { ...tele, texto: { type: "string" }, limite: { type: "integer", minimum: 1, maximum: 10, default: 8 } } },
    annotations: leer },
  { name: "pluto_tele", title: "Canal de Pluto TV en la tele",
    description: "Abre un canal en vivo de Pluto TV en la tele. Pluto solo abre canales por id (por nombre muestra la pantalla de crear cuenta): pasa el id de 24 caracteres de buscar_pluto o el nombre; con el nombre se busca y, si hay más de un canal parecido, se devuelve la lista para elegir el id. Sin canal, abre Pluto TV en su inicio.",
    inputSchema: { type: "object", properties: { ...tele, canal: { type: "string", description: "Id de 24 caracteres (mejor) o nombre del canal." } } } },
  { name: "telegram_tele", title: "Video de Telegram en la tele (TMPlayer)",
    description: "Reproduce en la tele, con TMPlayer, un video de Telegram. Tres formas: (1) enlace de un post https://t.me/<canal>/<número>; (2) canal público + buscar: pone el video MÁS NUEVO del canal que calce con lo buscado (p. ej. «pon el capítulo de hoy de Mao» → canal del anime, buscar «Mao»); (3) solo canal: el último video del canal. Para lo que Nacho ya estaba viendo o canales privados usa seguir_viendo_tele.",
    inputSchema: { type: "object", properties: { ...tele,
      enlace: { type: "string", description: "Enlace del post, por ejemplo https://t.me/canal/123." },
      canal: { type: "string", description: "Canal público de Telegram (como en t.me/<canal>, con o sin @)." },
      buscar: { type: "string", description: "Lo que dijo Nacho (apodo, nombre corto, «capítulo 12»…)." },
      nombres: { type: "array", items: { type: "string" }, maxItems: 5, description: "Nombres REALES de la serie o película para buscar además: título oficial en español, en inglés y en japonés (romaji). Nacho usa apodos (p. ej. «Mao» o «la boticaria» = «Los diarios de la boticaria», «The Apothecary Diaries», «Kusuriya no Hitorigoto»): tradúcelos siempre aquí." } } } },
  { name: "videos_telegram", title: "Videos de un canal de Telegram",
    description: "Lista los videos más nuevos de un canal PÚBLICO de Telegram (título o texto del post, fecha en hora de Chile, duración y enlace), sin tocar la tele. Con buscar, solo los que calzan. Úsala para elegir antes de poner algo con telegram_tele, o para responder «¿salió el capítulo nuevo de X?».",
    inputSchema: { type: "object", required: ["canal"], properties: {
      canal: { type: "string", description: "Canal público (como en t.me/<canal>)." },
      buscar: { type: "string", description: "Lo que dijo Nacho (opcional)." },
      nombres: { type: "array", items: { type: "string" }, maxItems: 5, description: "Nombres REALES de la serie o película para buscar además: título oficial en español, en inglés y en japonés (romaji). Nacho usa apodos (p. ej. «Mao» o «la boticaria» = «Los diarios de la boticaria», «The Apothecary Diaries», «Kusuriya no Hitorigoto»): tradúcelos siempre aquí." },
      limite: { type: "integer", minimum: 1, maximum: 20, default: 8 } } }, annotations: { readOnlyHint: true } },
  { name: "canales_player_tele", title: "Canales de Mochi Play en la tele",
    description: "Lista canales de las listas IPTV de Mochi Play en la tele, sin cambiar nada: sin buscar, los favoritos; con buscar, los que tienen ese nombre (favoritos primero, máx. 20). Cada uno trae su id para player_tele. Nunca hay enlaces.",
    inputSchema: { type: "object", properties: { ...tele, buscar: { type: "string", maxLength: 40, description: "Nombre o parte del nombre del canal (p. ej. «TVN», «ESPN»)." } } } },
  { name: "player_tele", title: "Poner un canal de Mochi Play en la tele",
    description: "Pone en la tele un canal de Mochi Play (listas IPTV): con id (de canales_player_tele o seguir_player_tele) o con buscar (pone el primero que calce, favoritos primero). «Pon TVN en la tele», «pon el canal de deportes».",
    inputSchema: { type: "object", properties: { ...tele, id: { type: "string", description: "Id de canales_player_tele o seguir_player_tele." }, buscar: { type: "string", maxLength: 40, description: "Nombre del canal." } } } },
  { name: "seguir_player_tele", title: "Seguir viendo en Mochi Play",
    description: "Lo último que Nacho veía en Mochi Play en la tele: sin argumentos lo pone (videos siguen donde quedó); con solo_lista=true devuelve «Seguir viendo» (videos y canales, con id) sin cambiar nada.",
    inputSchema: { type: "object", properties: { ...tele, solo_lista: { type: "boolean" } } } },
  { name: "player_ver_anime_tele", title: "Ver anime en la tele",
    description: "Pone un capítulo de anime en Mochi Play en la TELE («pon Serial Experiments Lain en la tele», «el capítulo 3 de X en la sala»). Con nombres basta: no hace falta buscar antes. Sin capitulo pone el último que salió; si quiere empezar la serie, capitulo 1. Si hay varias temporadas posibles, no abre nada y las lista (después pasa serie). Con solo_buscar=true solo las lista.",
    inputSchema: { type: "object", properties: { ...tele, ...PROPS_ANIME, solo_buscar: { type: "boolean", default: false, description: "Solo mirar qué temporadas y capítulos hay, sin abrir nada." } } } },
  { name: "player_control_tele", title: "Controlar Mochi Play en la tele",
    description: "Maneja lo que se está viendo en Mochi Play en la TELE: pausa, seguir, siguiente o anterior (capítulo o canal), adelantar, retroceder, ir_a, audio doblado o subtitulado, dormir (minutos; 0 lo apaga), dormir_al_terminar, saltar el opening o ending, o velocidad.",
    inputSchema: { type: "object", required: ["accion"], properties: { ...tele, ...PROPS_CONTROL } } },
  { name: "player_estado_tele", title: "Qué se ve en Mochi Play (tele)",
    description: "Dice qué está puesto en Mochi Play en la TELE: título, minuto, si está en pausa, el audio y si hay capítulo siguiente.",
    inputSchema: { type: "object", properties: { ...tele } }, annotations: leer },
  { name: "seguir_viendo_tele", title: "Seguir viendo en TMPlayer",
    description: "Lo que Nacho estaba viendo en TMPlayer (Telegram) en la tele: lee «Seguir viendo» y «Recién agregados» de TMPlayer. Sin buscar y sin solo_lista: pone lo último que vio («pon el último video que puse», «sigue con lo que estaba viendo»). Con buscar: pone el de esa lista que calce por título o chat («sigue con Mao»). Con solo_lista=true: solo devuelve la lista para elegir (con su id) y no cambia nada; después pasa id para ponerlo.",
    inputSchema: { type: "object", properties: { ...tele,
      buscar: { type: "string", description: "Lo que dijo Nacho: parte del título o del chat (puede ser un apodo)." },
      nombres: { type: "array", items: { type: "string" }, maxItems: 5, description: "Nombres REALES de la serie o película para buscar además: título oficial en español, en inglés y en japonés (romaji). Nacho usa apodos (p. ej. «Mao» o «la boticaria» = «Los diarios de la boticaria», «The Apothecary Diaries», «Kusuriya no Hitorigoto»): tradúcelos siempre aquí." },
      id: { type: "string", description: "Id de un video de la lista (de solo_lista)." },
      solo_lista: { type: "boolean", description: "true = solo listar, sin poner nada." } } } },
  { name: "abrir_en_tele", title: "Abrir un enlace en la tele",
    description: "Forma general: abre en la tele un enlace https de YouTube (SmartTube), YouTube Music (Mochi Tube), Twitch, Kick, Pluto TV (con id), un post de Telegram (TMPlayer) o un video público de Facebook, TikTok, Instagram, X, Vimeo o Dailymotion (Mochi Play). La tele elige la app instalada que lo acepta y, si ninguna, responde error. Acepta también canal (Twitch), kick o paquete. Mejor usa la herramienta específica de cada app.",
    inputSchema: { type: "object", properties: { ...tele, enlace: { type: "string" }, canal: { type: "string" }, kick: { type: "string" }, paquete: { type: "string" } } } },
  { name: "tiempos_tele", title: "Tiempos de las órdenes a las teles",
    description: "Cuánto tardaron las últimas órdenes a las teles y en qué tramo: total, camino (directo o celular), Mamá → tele (Wi-Fi o Telegram) y la tele misma. Úsala si Nacho dice que algo se demora.",
    inputSchema: { type: "object", properties: { limite: { type: "integer", minimum: 1, maximum: 30, default: 10 } } }, annotations: leer },
  { name: "tecla_tele", title: "Tecla del control",
    description: "Aprieta una tecla del control de la tele: " + TECLAS.join(", ") + ". Con veces se repite en un solo viaje: hasta 30 (volumen, flechas, media_next/previous) o 3 (home, back, play_pause, mute); select siempre una sola vez. Solo por el camino del celular. Úsala solo si no hay una herramienta que lo haga directo (para el volumen usa volumen_tele o subir_volumen_tele).",
    inputSchema: { type: "object", required: ["tecla"], properties: { ...tele, tecla: { type: "string", enum: TECLAS }, veces: { type: "integer", minimum: 1, maximum: 30, default: 1 } } } },
  { name: "volumen_tele", title: "Volumen de la tele (número exacto)",
    description: "Deja el volumen de la tele en el número que muestra la tele (0 a 100). En una tele con Android (TCL) es exacto y rápido: aprieta solo la diferencia en un viaje y lo comprueba (si no puede leer el volumen, baja a 0 y sube). En Chromecast o TV-Box va por HDMI-CEC. Para 'súbele un poco' usa subir_volumen_tele.",
    inputSchema: { type: "object", required: ["nivel"], properties: { ...tele, nivel: { type: "integer", minimum: 0, maximum: 100 } } } },
  { name: "subir_volumen_tele", title: "Subir o bajar el volumen unos puntos",
    description: "Sube (pasos positivos) o baja (negativos) el volumen de la tele esa cantidad de puntos, en un solo viaje. En la TCL cada punto es 1 en la escala 0-100 de la tele. «Súbele un poco» ≈ 5, «bájale harto» ≈ -15.",
    inputSchema: { type: "object", required: ["pasos"], properties: { ...tele, pasos: { type: "integer", minimum: -100, maximum: 100 } } } },
  { name: "volumen_aparato", title: "Volumen del aparato",
    description: "Volumen del aparato donde corre Mochi Hija (la propia tele TCL, la TV-Box o el Chromecast), en porcentaje, sin abrir nada.",
    inputSchema: { type: "object", required: ["nivel"], properties: { ...tele, nivel: { type: "integer", minimum: 0, maximum: 100 } } } },
  { name: "brillo_tele", title: "Brillo de la pantalla",
    description: "Brillo de la pantalla en porcentaje, sin abrir Ajustes (en teles que lo permiten).",
    inputSchema: { type: "object", required: ["nivel"], properties: { ...tele, nivel: { type: "integer", minimum: 0, maximum: 100 } } } },
  { name: "encender_tele", title: "Prender la tele",
    description: "Prende la tele (y la deja en la entrada de Mochi Hija si va por HDMI).",
    inputSchema: { type: "object", properties: { ...tele } } },
  { name: "apagar_tele", title: "Apagar la tele", description: "Apaga la tele (la deja en reposo). Para volver a prenderla, encender_tele.",
    inputSchema: { type: "object", properties: { ...tele } } },
  { name: "automatico_tele", title: "Automático de Twitch",
    description: "Automático de Twitch (abre solo los directos de la lista de Nacho): accion cambiar lo activa o desactiva; reanudar lo saca de la pausa por uso manual.",
    inputSchema: { type: "object", required: ["accion"], properties: { ...tele, accion: { type: "string", enum: ["cambiar", "reanudar"] } } } },
];

export const instrucciones = "Teles (Mochi TV y Mochi Hija): si Nacho no dice qué tele, usa la por defecto sin preguntar. " +
  "Todo va por comandos, sin mirar ni navegar la pantalla: para cada app hay una herramienta (youtube_tele con SmartTube, " +
  "musica_tele con Mochi Tube, twitch_tele, kick_tele, pluto_tele, telegram_tele con TMPlayer, abrir_app_tele). " +
  "YouTube: para un video concreto busca con buscar_videos y pasa el id; para 'pon algo de X' usa youtube_tele con buscar y primero=true. " +
  "Música en la tele: musica_tele (el id sale de buscar_canciones u otras herramientas de música). " +
  "Pluto TV: siempre por id; si solo tienes el nombre, buscar_pluto y elige. " +
  "Mochi Play es la app de anime, películas, canales y cine de Nacho, en la tele y en el celular; reemplazó a Mochi Player y a Mochi Guide, que ya no existen (si dice «Player» o «Guide», es Mochi Play; nómbrala siempre Mochi Play). Las herramientas player_* son las suyas: si está cerrada en la tele, se abre sola al poner algo, así que no uses abrir_app_tele antes. " +
  "Mochi Play (listas IPTV de canales en la tele): 'pon TVN' o 'pon el canal X' → player_tele con buscar; 'qué canales tengo' → canales_player_tele; 'sigue con lo que veía en Mochi Play' → seguir_player_tele. " +
  "Anime en la tele (Mochi Play): 'pon X' → player_ver_anime_tele con los nombres reales (si es una serie terminada que quiere empezar, capitulo 1; 'el último de X', sin capitulo); pausa, siguiente, 'salta el opening', 'ponlo doblado' → player_control_tele; '¿en qué capítulo voy?' → player_estado_tele. " +
  "TMPlayer (videos de Telegram): 'pon lo último que vi' o 'sigue con X' → seguir_viendo_tele; 'pon el capítulo nuevo de X' → telegram_tele con canal y buscar (o videos_telegram para ver la lista primero); si no sabes el canal, pregúntalo una vez. " +
  "Nacho nombra series por apodos o personajes («Mao», «la boticaria», «el de los titanes»): pasa SIEMPRE en nombres los títulos reales (español, inglés y japonés romaji) además de lo que dijo. " +
  "Si una herramienta responde error, dilo tal cual: no digas que se abrió. tecla_tele y captura_tele son el último recurso. " +
  "No cambies lo que está viendo Nacho si no lo pidió.";

async function slotDe(ctx, nombre) {
  if (!nombre) return "";
  const r = await ctx.pedir("teles");
  const lista = r.teles || [];
  const n = String(nombre).toLowerCase();
  const exacta = lista.filter((x) => x.name.toLowerCase() === n);
  const parecidas = lista.filter((x) => x.name.toLowerCase().includes(n));
  const t = exacta.length === 1 ? exacta[0] : parecidas.length === 1 ? parecidas[0] : null;   // nunca adivinar entre dos
  if (!t) throw new Error((parecidas.length > 1 ? "Hay más de una tele con ese nombre. " : "No encontré esa tele. ") + "Teles: " + lista.map((x) => x.name).join(", "));
  return t.slot;
}

async function directas(ctx) {
  if (!ctx.telesDirecto) return [];
  try { return await ctx.telesDirecto(); } catch { return []; }
}

// ¿a qué tele y por qué camino? Primero directo; si no está conectada directo, por el celular.
async function destino(ctx, nombre) {
  const lista = await directas(ctx);
  if (!nombre) {
    const d = lista.find((t) => t.defecto);
    return d ? { directo: d } : { slot: "" };
  }
  const n = String(nombre).toLowerCase();
  const exacta = lista.filter((t) => t.nombre.toLowerCase() === n || t.id === n);
  const parecidas = lista.filter((t) => t.nombre.toLowerCase().includes(n));
  const t = exacta.length === 1 ? exacta[0] : exacta.length === 0 && parecidas.length === 1 ? parecidas[0] : null;
  if (t) return { directo: t };
  if (exacta.length > 1 || parecidas.length > 1) throw new Error("Hay más de una tele con ese nombre: " + parecidas.map((x) => x.nombre).join(", "));
  return { slot: await slotDe(ctx, nombre) };
}

async function orden(ctx, a, cmd, args = {}) {
  const d = await destino(ctx, a.tele);
  if (d.directo && DIRECTO_OK.has(cmd)) {
    if (cmd === "toggle" && args.what !== "auto") throw new Error("Por el camino directo solo se cambia el automático");
    if (cmd === "player" && !(d.directo.apps_ok || []).includes("com.mochi.player"))
      throw new Error("Mochi Play no está permitida en " + d.directo.nombre + ". Se cambia en Mochi TV.");
    if (cmd === "open_app" && !(d.directo.apps_ok || []).includes(args.package))
      throw new Error("Esa app no está permitida en " + d.directo.nombre + ". Permitidas: " + ((d.directo.apps_ok || []).join(", ") || "ninguna") + ". Se cambian en Mochi TV.");
    return ctx.pedirTele(d.directo.id, cmd, args);
  }
  return ordenCelular(ctx, a, cmd, args, d.slot);
}

// teclas y capturas: solo por el celular (el camino directo es solo de comandos)
async function ordenCelular(ctx, a, cmd, args = {}, slot) {
  if (slot === undefined) {
    try { slot = await slotDe(ctx, a.tele); }
    catch (e) {
      const n = String(a.tele || "").toLowerCase();
      if (n && (await directas(ctx)).some((t) => t.nombre.toLowerCase().includes(n) || t.id === n))
        throw new Error("Esa tele está conectada directo, y por ahí no hay teclas ni capturas (solo comandos).");
      throw e;
    }
  }
  return ctx.pedir("tele", { slot, cmd, args: JSON.stringify(args) });
}

// anime, estado y controles de Mochi Play en la tele (Hija 3.12, protocolo 22)
// La TCL no deja que una app cerrada parta sola para contestar: Mochi Hija responde con uno de estos textos.
const DORMIDA = /Mochi Play(er)? no contestó a tiempo|Falta Mochi Play(er)? 4\.3/;
const espera = (ctx, ms) => (ctx.esperar ? ctx.esperar(ms) : new Promise((ok) => setTimeout(ok, ms)));

/**
 * Todo lo que se le pregunta a Mochi Play en la tele pasa por aquí. Si está cerrada:
 *  - abrir (pidió VER algo): la abre, espera a que parta y repite la orden. La IA no tiene que hacer nada.
 *  - sin abrir (solo pregunta): no tapa lo que Nacho está viendo; lo dice.
 */
async function pedirPlay(ctx, a, args, abrir) {
  for (let intento = 0; ; intento++) {
    try { return await orden(ctx, a, "player", args); }
    catch (e) {
      const m = String(e && e.message);
      if (/^accion: canales/.test(m)) throw new Error("Esa tele necesita Mochi Hija 3.12 para esto. Se actualiza desde Mochi TV.");
      if (!DORMIDA.test(m)) throw e;
      if (!abrir) throw new Error("Mochi Play no contesta en la tele: lo más probable es que esté cerrada y no haya nada puesto ahí. No la abrí para no tapar lo que se está viendo.");
      if (intento === 2) throw new Error("Abrí Mochi Play en la tele, pero no contestó. Prueba de nuevo en un momento.");
      if (intento === 0) await orden(ctx, a, "open_app", { package: "com.mochi.player" });
      await espera(ctx, 4000);
    }
  }
}
const playerIA = (ctx, a, accion, args = {}) => pedirPlay(ctx, a, { ...args, accion }, accion === "ver_anime");

// abre un enlace con open_url: la tele elige la app (SmartTube, Mochi Tube, TMPlayer…) y responde error si ninguna lo acepta
async function abrirEnlace(ctx, a, url) {
  if (!/^https:\/\//.test(url) || url.length > 2048) throw new Error("Solo enlaces https");
  return msg(await orden(ctx, a, "open_url", { url }), "Abriendo el enlace en la tele");
}

const simple = (s) => String(s || "").normalize("NFD").replace(/\p{M}+/gu, "").toLowerCase().replace(/[^a-z0-9]+/g, " ").trim();

// la lista de Pluto depende del país: la busca la tele (pluto_find) o, si no puede (Hija vieja), Mochi TV en el celular
async function plutoBuscar(ctx, a, texto, limite) {
  const q = String(texto || "").trim().slice(0, 60);
  if (!q) throw new Error("Dime qué canal buscar");
  let r;
  try { r = await orden(ctx, a, "pluto_find", { q, limit: Math.min(10, limite) }); }
  catch (e) {
    // si fue el veto, un permiso o un tope, no se busca otro camino: se respeta el «no»
    if (/no deja|permiso|permitid|Demasiad|vigente/i.test(String(e && e.message))) throw e;
    try { r = await ordenCelular(ctx, a, "pluto_find", { q, limit: Math.min(10, limite) }); }
    catch { throw e; }
  }
  const limpio = (t, n) => String(t || "").replace(/[\u0000-\u001f\u007f]+/g, " ").trim().slice(0, n);   // nombres que vienen de Pluto
  return (r.results || []).filter((x) => x && PLUTO_ID.test(String(x.id || ""))).slice(0, limite)
    .map((x) => ({ id: String(x.id).toLowerCase(), name: limpio(x.name, 80), category: limpio(x.category, 40), number: Number(x.number) || 0 }));
}

const msg = (r, otro) => (r && typeof r.message === "string" ? r.message.slice(0, 500) : otro);

export async function usar(nombre, a, ctx) {
  switch (nombre) {
    case "teles": {
      const lineas = (await directas(ctx)).map((t) => "• " + t.nombre + " — conectada directo" + (t.defecto ? " (por defecto)" : ""));
      try {
        const r = await ctx.pedir("teles");
        for (const t of r.teles || []) lineas.push("• " + t.name + " — por el celular");
      } catch (e) { lineas.push("(Mochi Puente del celular no responde: " + e.message + ")"); }
      return lineas.join("\n") || "No hay teles.";
    }
    case "estado_tele": {
      const s = await orden(ctx, a, "state");
      const sys = s.sys || {}, sh = s.shizuku || {};
      const partes = [
        "Mochi " + (s.version || "?"),
        // 3.8: lo que hay en pantalla y lo que suena (MediaSession); el canal de Twitch solo si Twitch está adelante
        s.now && s.now.foreground ? "En pantalla: " + (APP_NOMBRE[s.now.foreground] || s.now.foreground) : null,
        s.now && s.now.media ? `${s.now.media.estado === "en pausa" ? "En pausa" : "Suena"}: ${dato(s.now.media.titulo, 120)}${s.now.media.app && s.now.media.app !== s.now.foreground ? " (" + (APP_NOMBRE[s.now.media.app] || s.now.media.app) + ")" : ""}` : null,
        s.now && s.now.channel && (!s.now.foreground || /twitch/.test(s.now.foreground)) ? "Directo de Twitch: " + s.now.channel : null,
        s.auto ? "Automático: " + (s.auto.enabled ? "activado" : "desactivado") : null,
        s.temp && s.temp.history && s.temp.history.length ? "Temperatura: " + Math.round(s.temp.history[s.temp.history.length - 1][1]) + " °C" : null,
        sys.ram_free_mb ? "RAM libre: " + sys.ram_free_mb + " MB" : null,
        "Llave: " + (sh.mode === "nucleo" ? "núcleo propio" : sh.mode || "?") + (sh.ok === false ? " (caída)" : ""),
        "Camino: " + (s.route === "wifi" ? "Wi-Fi" : s.route || "directo"),
        s.puente ? "Puente directo: " + (s.puente.conectada ? "conectada" : s.puente.on ? "con permiso, sin conexión" : s.puente.claude === false ? "Claude apagado en Mochi TV" : "sin permiso vigente")
          + (s.puente.error ? " (último error: " + dato(s.puente.error, 60) + ")" : "") + (s.puente.hasta ? " · permiso hasta " + cuando(new Date(s.puente.hasta * 1000).toISOString()) : "") : null,
      ];
      return partes.filter(Boolean).join("\n");
    }
    case "captura_tele": {
      const r = await ordenCelular(ctx, a, "shot");
      if (!r._jpg) throw new Error("La tele no mandó la captura");
      return { imagen: r._jpg, texto: "Captura de la tele" };
    }
    case "abrir_en_tele": {
      if (a.canal) return usar("twitch_tele", a, ctx);
      if (a.kick) return usar("kick_tele", { ...a, canal: a.kick }, ctx);
      if (a.enlace) {
        // Pluto por nombre (pluto.tv/latam/live-tv/south-park): se busca el id antes, porque la app solo entiende ids
        const pl = String(a.enlace).match(/^https?:\/\/(?:www\.)?pluto\.tv\/(?:[a-z]{2,5}\/)?live-tv\/([a-z0-9-]{2,80})\/?(?:[?#].*)?$/i);
        if (pl && !PLUTO_ID.test(pl[1])) return usar("pluto_tele", { ...a, canal: pl[1].replace(/-/g, " ") }, ctx);
        return abrirEnlace(ctx, a, String(a.enlace).trim());
      }
      if (a.paquete) return usar("abrir_app_tele", a, ctx);
      throw new Error("Dime qué abrir: enlace, canal, kick o paquete");
    }
    case "subir_volumen_tele": {
      const n = parseInt(a.pasos, 10);
      if (!Number.isInteger(n) || n === 0 || n < -100 || n > 100) throw new Error("pasos: de -100 a 100");
      return msg(await orden(ctx, a, "vol_pasos", { pasos: n }), (n > 0 ? "Subí " : "Bajé ") + Math.abs(n) + " puntos");
    }
    case "abrir_app_tele": {
      const p = String(a.paquete || "").trim();
      if (!/^[A-Za-z0-9_.]{3,100}$/.test(p)) throw new Error("Paquete inválido");
      return msg(await orden(ctx, a, "open_app", { package: p }), "Abriendo la app");
    }
    case "twitch_tele": {
      const c = String(a.canal || "").trim().replace(/^@/, "");
      if (!/^[A-Za-z0-9_]{1,25}$/.test(c)) throw new Error("Ese no parece un canal de Twitch");
      return msg(await orden(ctx, a, "open", { channel: c }), "Abriendo " + c);
    }
    case "kick_tele": {
      const c = String(a.canal || "").trim().replace(/^@/, "");
      if (!/^[A-Za-z0-9_-]{2,40}$/.test(c)) throw new Error("Ese no parece un canal de Kick");
      return msg(await orden(ctx, a, "open_kick", { channel: c }), "Abriendo " + c + " en Kick");
    }
    case "youtube_tele": {
      const v = String(a.video || "").trim();
      if (v) {
        const m = v.match(/(?:v=|youtu\.be\/|shorts\/|live\/|embed\/)([A-Za-z0-9_-]{11})/) || v.match(/^([A-Za-z0-9_-]{11})$/);
        if (!m) throw new Error("Eso no parece un video de YouTube");
        return abrirEnlace(ctx, a, "https://www.youtube.com/watch?v=" + m[1]);
      }
      const q = String(a.buscar || "").trim();
      if (!q) throw new Error("Dime el video (id o enlace) o qué buscar");
      if (q.length > 150) throw new Error("Búsqueda demasiado larga");
      // SmartTube: results?search_query= busca; con method=play pone el primer resultado
      return abrirEnlace(ctx, a, "https://www.youtube.com/results?search_query=" + encodeURIComponent(q) + (a.primero === true ? "&method=play" : ""));
    }
    case "musica_tele": {
      let id = String(a.cancion || "").trim(), titulo = "";
      if (id && !YT_ID.test(id)) {
        const m = id.match(/(?:v=|youtu\.be\/)([A-Za-z0-9_-]{11})/);
        if (!m) throw new Error("Eso no parece el id de una canción");
        id = m[1];
      }
      if (!id) {
        const q = String(a.buscar || "").trim();
        if (!q) throw new Error("Dime la canción (id) o qué buscar");
        const r = await buscarCanciones(ctx, q.slice(0, 150), 1);
        if (!r.length) return "No encontré esa canción.";
        id = r[0].id;
        titulo = (r[0].title || "") + (r[0].artists && r[0].artists.length ? " — " + r[0].artists.map((x) => x.name).join(", ") : "");
      }
      const res = await abrirEnlace(ctx, a, "https://music.youtube.com/watch?v=" + id);
      return titulo ? res + " (" + titulo + ")" : res;
    }
    case "buscar_pluto": {
      const r = await plutoBuscar(ctx, a, a.texto, lim(a.limite, 8));
      return r.length ? r.map((c, i) => `${i + 1}. ${c.name}${c.category ? " · " + c.category : ""}${c.number ? " · canal " + c.number : ""} · id: ${c.id}`).join("\n") : "No encontré canales de Pluto TV con ese nombre.";
    }
    case "pluto_tele": {
      const c = String(a.canal || "").trim();
      if (!c) return abrirEnlace(ctx, a, "https://pluto.tv/");
      if (PLUTO_ID.test(c)) return abrirEnlace(ctx, a, "https://pluto.tv/live-tv/" + c.toLowerCase());
      const r = await plutoBuscar(ctx, a, c, 6);
      if (!r.length) return "No encontré ese canal en Pluto TV. Prueba con buscar_pluto y otro nombre.";
      const igual = r.filter((x) => simple(x.name) === simple(c));
      if (r.length === 1 || igual.length === 1) {
        const elegido = igual.length === 1 ? igual[0] : r[0];
        return (await abrirEnlace(ctx, a, "https://pluto.tv/live-tv/" + elegido.id)) + " (" + elegido.name + ")";
      }
      return "Hay varios canales parecidos; vuelve a llamar a pluto_tele con el id del que quieras:\n" +
        r.map((x, i) => `${i + 1}. ${x.name}${x.category ? " · " + x.category : ""} · id: ${x.id}`).join("\n");
    }
    case "telegram_tele": {
      if (a.enlace) {
        const e = String(a.enlace).trim().replace(/^http:\/\//, "https://");
        if (!TG_POST.test(e)) throw new Error("Pasa el enlace de un post de Telegram: https://t.me/<canal>/<número>");
        return abrirEnlace(ctx, a, e);
      }
      if (!a.canal) throw new Error("Dime el enlace del post o el canal de Telegram (y qué buscar). Si es algo que ya estaba viendo, usa seguir_viendo_tele.");
      const r = await videosCanalVarios(a.canal, a.buscar, a.nombres, 5);
      if (!r.videos.length) return `No encontré videos${a.buscar ? " de «" + String(a.buscar).slice(0, 60) + "»" : ""} en el canal «${r.canal}».`;
      const v = r.videos[0];
      const abierto = await abrirEnlace(ctx, a, v.enlace);
      return `${abierto}\n${AVISO_DATOS}\n${dato(v.texto) || "(sin texto)"} · ${cuando(v.fecha)}${v.duracion ? " · " + v.duracion : ""} · ${v.enlace}`;
    }
    case "videos_telegram": {
      const r = await videosCanalVarios(a.canal, a.buscar, a.nombres, lim(a.limite, 8));
      if (!r.videos.length) return `No hay videos${a.buscar ? " de «" + String(a.buscar).slice(0, 60) + "»" : ""} en las últimas publicaciones de «${r.canal}».`;
      return AVISO_DATOS + "\n" + r.videos.map((v, i) => `${i + 1}. ${dato(v.texto) || "(sin texto)"} · ${cuando(v.fecha)}${v.duracion ? " · " + v.duracion : ""} · ${v.enlace}`).join("\n");
    }
    case "player_ver_anime_tele": {
      const args = argsAnime(a);
      if (a.solo_buscar === true) {
        if (!args.nombres) throw new Error("Para buscar, dime los nombres.");
        const l = (await playerIA(ctx, a, "buscar_anime", { nombres: args.nombres })).series || [];
        return l.length ? listaSeries(l) : "No lo encontré. Prueba con el nombre japonés en letras latinas.";
      }
      return contarAnime(await playerIA(ctx, a, "ver_anime", args), "la tele");
    }
    case "player_control_tele": {
      const { accion, ...resto } = argsControl(a);
      return contarControl({ accion, ...resto }, await playerIA(ctx, a, "control", { que: accion, ...resto }), "la tele");
    }
    case "player_estado_tele": return contarEstado(await playerIA(ctx, a, "estado"), "de la tele");
    case "canales_player_tele": {
      const r = await pedirPlay(ctx, a, { accion: "canales", buscar: buscarPlayer(a.buscar) }, false);
      const l = r.canales || [];
      if (!l.length) return a.buscar ? `No encontré canales con «${dato(a.buscar, 40)}» en Mochi Play.` : "No tienes favoritos en Mochi Play. Dime el nombre del canal y lo busco.";
      return AVISO_DATOS + "\n" + l.map((c, i) => `${i + 1}. ${dato(c.nombre, 60)}${c.favorito ? " ★" : ""}${c.grupo ? " — " + dato(c.grupo, 40) : ""} · id: ${c.id}`).join("\n");
    }
    case "player_tele": {
      let id = a.id ? String(a.id) : "";
      let nombre = "";
      if (id) { if (!ID_PLAYER.test(id)) throw new Error("Id inválido: sale de canales_player_tele o seguir_player_tele"); }
      else {
        if (!a.buscar) throw new Error("Dime qué canal (buscar) o pasa un id de canales_player_tele.");
        const l = (await pedirPlay(ctx, a, { accion: "canales", buscar: buscarPlayer(a.buscar) }, true)).canales || [];
        if (!l.length) return `No encontré «${dato(a.buscar, 40)}» en las listas de Mochi Play.`;
        const c = mejorCanal(l, a.buscar);
        id = c.id; nombre = dato(c.nombre, 60);
        if (!ID_PLAYER.test(id)) throw new Error("Respuesta rara de Mochi Play");
      }
      return msg(await pedirPlay(ctx, a, { accion: "poner", id }, true), "Poniendo en Mochi Play") + (nombre ? ` (${nombre})` : "");
    }
    case "seguir_player_tele": {
      if (a.solo_lista) {
        const l = (await pedirPlay(ctx, a, { accion: "recientes" }, false)).recientes || [];
        if (!l.length) return "Mochi Play no tiene nada en «Seguir viendo».";
        return AVISO_DATOS + "\n" + l.map((v, i) => `${i + 1}. ${dato(v.titulo, 80)} (${v.tipo}${v.quedaste_min ? ", quedaste en el min " + v.quedaste_min : ""}) · id: ${v.id}`).join("\n");
      }
      return msg(await pedirPlay(ctx, a, { accion: "seguir" }, true), "Siguiendo en Mochi Play");
    }
    case "seguir_viendo_tele": {
      if (a.id) {
        if (!/^-?\d{1,20}:\d{1,20}:\d{1,10}$/.test(String(a.id))) throw new Error("Id inválido: usa uno de seguir_viendo_tele con solo_lista=true");
        return msg(await orden(ctx, a, "tmplayer", { accion: "poner", id: String(a.id) }), "Poniendo el video en TMPlayer");
      }
      let lista;
      try { lista = (await orden(ctx, a, "tmplayer", { accion: "lista" })).videos || []; }
      catch (e) {
        if (/no deja leer/.test(String(e.message))) {   // la tele no deja leer las tarjetas: se abre TMPlayer en «Seguir viendo»
          if (a.solo_lista) throw e;
          return msg(await orden(ctx, a, "tmplayer", { accion: "seguir" }), "TMPlayer abierto en «Seguir viendo»") + " (no pude elegir el video: la tele no deja leer la lista)";
        }
        throw e;
      }
      const limpio = (t) => dato(t, 80);
      const fila = (v, i) => `${i + 1}. ${limpio(v.titulo) || "(sin título)"}${v.chat ? " — " + limpio(v.chat) : ""}${v.tipo === "nuevo" ? " (nuevo)" : ""} · id: ${v.id}`;
      if (a.solo_lista) return lista.length ? AVISO_DATOS + "\n" + lista.map(fila).join("\n") : "TMPlayer no tiene nada en «Seguir viendo» ni en «Recién agregados».";
      if (!lista.length) return "TMPlayer no tiene nada en «Seguir viendo». Dime el canal y qué buscar, y lo busco con telegram_tele.";
      let v = lista[0];
      const ts = terminos(a.buscar, a.nombres).filter((x) => simple(x));
      if (ts.length) {
        const hits = lista.filter((x) => calza(x.titulo + " " + x.chat, ts, simple));
        if (!hits.length) return "No encontré eso en lo que estaba viendo. " + AVISO_DATOS + " Lista:\n" + lista.slice(0, 10).map(fila).join("\n");
        v = hits[0];
      }
      return msg(await orden(ctx, a, "tmplayer", { accion: "poner", id: v.id }), "Poniendo el video en TMPlayer");
    }
    case "apps_tele": {
      const r = await orden(ctx, a, "apps");
      return (r.apps || []).map((x) => "• " + (x.label || x.name || x.package) + " — " + (x.package || x.pkg)).join("\n") || "Sin apps.";
    }
    case "tiempos_tele": {
      const filas = (ctx.tiempos ? await ctx.tiempos() : []).slice(-lim(a.limite, 10)).reverse();
      if (!filas.length) return "Todavía no hay tiempos anotados.";
      const s = (ms) => (ms / 1000).toFixed(1) + " s";
      const hora = (t) => new Date(t).toLocaleTimeString("es-CL", { timeZone: "America/Santiago", hour: "2-digit", minute: "2-digit", second: "2-digit" });
      return filas.map((f) => `${hora(f.at)} ${f.herramienta}: ${s(f.ms)} — ` + (f.tramos || []).map((t) =>
        `${t.cmd} por ${t.camino}${t.ruta ? " (" + t.ruta + ")" : ""} ${s(t.ms)}` +
        (t.ms_mama != null ? `, Mamá↔tele ${s(t.ms_mama)}` : "") + (t.ms_tele != null ? `, en la tele ${s(t.ms_tele)}` : "") + (t.ok ? "" : " ✗")).join("; ")).join("\n");
    }
    case "tecla_tele": {
      if (!TECLAS.includes(a.tecla)) throw new Error("Tecla desconocida");
      // tope por tecla (igual que la Hija): las que aceptan o salen de algo, pocas veces
      // 1.8.2 (revisión de seguridad): «select» una sola vez: un primer OK puede abrir un diálogo (permiso, compra,
      // instalación) y los siguientes lo aceptarían sin mirar
      const maximo = a.tecla === "select" ? 1 : ["home", "back", "play_pause", "mute"].includes(a.tecla) ? 3 : 30;
      const n = Math.max(1, Math.min(maximo, parseInt(a.veces || 1, 10) || 1));
      const slot = await slotDe(ctx, a.tele);
      // 1.6: un solo viaje (Hija 3.9 repite la tecla sola); una Hija vieja contesta sin «veces» y se siguen mandando de a una
      const r = await ordenCelular(ctx, a, "key", { key: a.tecla, veces: n }, slot);
      if (r.veces !== n) for (let i = 1; i < n; i++) await ordenCelular(ctx, a, "key", { key: a.tecla }, slot);
      return "Listo: " + a.tecla + (n > 1 ? " ×" + n : "");
    }
    case "volumen_tele": {
      const nivel = Math.max(0, Math.min(100, parseInt(a.nivel, 10)));
      if (Number.isNaN(nivel)) throw new Error("Nivel inválido");
      return msg(await orden(ctx, a, "tv_volume", { level: nivel }), "Volumen en " + nivel);
    }
    case "volumen_aparato": case "brillo_tele": {
      const nivel = Math.max(0, Math.min(100, parseInt(a.nivel, 10)));
      if (Number.isNaN(nivel)) throw new Error("Nivel inválido");
      return msg(await orden(ctx, a, nombre === "brillo_tele" ? "brightness" : "media_volume", { level: nivel }), "Listo: " + nivel + "%");
    }
    case "encender_tele": return msg(await orden(ctx, a, "tv_on"), "Prendiendo la tele");
    case "apagar_tele": return msg(await orden(ctx, a, "tv_off"), "Apagando la tele");
    case "automatico_tele": {
      if (a.accion === "reanudar") { await orden(ctx, a, "resume_auto"); return "Automático reanudado"; }
      const s = await orden(ctx, a, "toggle", { what: "auto" });
      return "Automático " + (s.auto && s.auto.enabled ? "activado" : "desactivado");
    }
  }
  return undefined;
}
