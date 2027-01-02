// Módulo Mochi Play (celular): anime de las fuentes de la app, canales IPTV, seguir viendo, controles y la cartelera de Muvix.
// Todo va por la op "app" a una tabla fija del celular (App.java). Mochi Play revisa de nuevo cada pedido, nunca
// entrega enlaces (solo nombres e ids) y se apaga en Mochi Play › Ajustes › IA › «Permitir que la IA controle esta app».
const pedir = (ctx, metodo, args) => ctx.pedir("app", args ? { app: "player", metodo, args } : { app: "player", metodo });
const texto = (s, n) => String(s ?? "").replace(/[\u0000-\u001f\u007f]/g, " ").trim().slice(0, n);
const SERIE = /^(?:[a-z0-9]{2,12}:)?[a-z0-9-]{1,120}$/, ID = /^[cr][0-9a-f]{16}$/;
const hora = (s) => { s = Math.max(0, Math.round(s)); const h = Math.floor(s / 3600), m = Math.floor(s / 60) % 60, x = String(s % 60).padStart(2, "0"); return h ? `${h}:${String(m).padStart(2, "0")}:${x}` : `${m}:${x}`; };
const nombresDe = (a) => (Array.isArray(a.nombres) ? a.nombres : a.nombres ? [a.nombres] : []).map((x) => texto(x, 80)).filter((x) => x.length > 1).slice(0, 5);
const linea = (s) => `${s.titulo} — ${s.capitulos ? `va en el capítulo ${s.ultimo}` : "sin capítulos todavía"}${s.estreno ? ` · estreno ${s.estreno}` : ""} ${s.sitio ? ` · ${s.sitio}` : ""} · serie: ${s.serie}`;
const NOMBRES = { type: "array", items: { type: "string", maxLength: 80 }, minItems: 1, maxItems: 5,
  description: "Títulos REALES del anime, el japonés en letras latinas primero (así los guarda el sitio), después inglés y español. Traduce tú los apodos y personajes: «la Mao» o «la boticaria» → [\"Kusuriya no Hitorigoto\", \"The Apothecary Diaries\", \"Los diarios de la boticaria\"]." };

const CONTROLES = ["pausa", "seguir", "siguiente", "anterior", "adelantar", "retroceder", "ir_a", "doblado", "subtitulado", "dormir", "dormir_al_terminar", "saltar", "velocidad"];
// Lo mismo para el celular y para la tele (tele.js): los argumentos, revisados, y cómo se cuentan las respuestas.
export const PROPS_ANIME = { nombres: NOMBRES,
  serie: { type: "string", maxLength: 120, description: "Id de la serie (de player_buscar_anime), si ya lo tienes." },
  capitulo: { type: "number", minimum: 0, description: "Número del capítulo. Sin esto: el último." },
  audio: { type: "string", enum: ["subtitulado", "doblado"], description: "Solo si lo pide; queda recordado." } };
/** Solo en el celular (Mochi Play 6.0): se ubica con la biblioteca. La tele sigue con PROPS_ANIME tal cual. */
const PROPS_ANIME_CELULAR = { ...PROPS_ANIME,
  temporada: { type: "integer", minimum: 1, maximum: 50, description: "Número de temporada («el 10 de la temporada 2»). Sin capitulo: el que le toca de esa temporada. Solo series de su biblioteca." },
  en_que_voy: { type: "boolean", description: "true para «el que me toca», «sigue donde iba» o «el siguiente de X»: el capítulo después del último que vio, según su biblioteca." } };
/** Argumentos de player_ver_anime en el celular: los de siempre más temporada y en_que_voy, validados. */
export function argsAnimeCelular(a) {
  const args = argsAnime(a);
  if (a.temporada !== undefined && a.temporada !== null) {
    const t = Number(a.temporada);
    if (!Number.isInteger(t) || t < 1 || t > 50) throw new Error("Temporada inválida.");
    args.temporada = t;
  }
  if (a.en_que_voy === true) args.en_que_voy = true;
  if ((args.temporada || args.en_que_voy) && args.serie) throw new Error("Con temporada o en_que_voy pasa nombres, no serie.");
  return args;
}
export const PROPS_CONTROL = {
  accion: { type: "string", enum: CONTROLES },
  velocidad: { type: "number", enum: [0.5, 0.75, 1, 1.25, 1.5, 2], description: "Solo para velocidad. Se recuerda en esa serie." },
  minutos: { type: "integer", minimum: 0, maximum: 180, description: "Solo para dormir: en cuántos minutos se pausa (0 = apagar)." },
  segundos: { type: "integer", minimum: 0, maximum: 10800, description: "Para adelantar y retroceder (10 si no dice) o el punto exacto en ir_a." } };
export const PROPS_GUSTOS = { volumen_estable: { type: "boolean" }, tamano: { type: "string", enum: ["chicos", "normales", "grandes"] }, fondo: { type: "string", enum: ["con", "sin"] }, altura: { type: "string", enum: ["abajo", "arriba"] } };
export function argsGustos(a) {
  const args = {};
  if (a.volumen_estable !== undefined) { if (typeof a.volumen_estable !== "boolean") throw new Error("volumen_estable: true o false."); args.volumen_estable = a.volumen_estable; }
  for (const k of ["tamano", "fondo", "altura"]) if (a[k] !== undefined) { if (!PROPS_GUSTOS[k].enum.includes(a[k])) throw new Error(`${k}: ${PROPS_GUSTOS[k].enum.join(", ")}.`); args[k] = a[k]; }
  return args;
}
export function argsDescargar(a) {
  const args = argsAnime({ nombres: a.nombres, serie: a.serie, capitulo: a.capitulo });
  if (!Number.isInteger(args.capitulo) || args.capitulo < 1) throw new Error("Dime qué capítulo.");
  return args;
}
export function argsAnime(a) {
  const args = {}, n = nombresDe(a);
  if (a.serie) { if (!SERIE.test(String(a.serie))) throw new Error("Serie inválida: sale de player_buscar_anime."); args.serie = String(a.serie); }
  else if (n.length) args.nombres = n;
  else throw new Error("Dime qué anime (nombres).");
  if (a.capitulo !== undefined && a.capitulo !== null) {
    const c = Number(a.capitulo);
    if (!Number.isFinite(c) || c < 0 || c > 5000) throw new Error("Capítulo inválido.");
    args.capitulo = c;
  }
  if (a.audio !== undefined) { if (!["subtitulado", "doblado"].includes(a.audio)) throw new Error("audio: subtitulado o doblado."); args.audio = a.audio; }
  return args;
}
export function argsControl(a) {
  const acc = String(a.accion || "");
  if (!CONTROLES.includes(acc)) throw new Error("Acción no permitida.");
  const args = { accion: acc };
  if (["adelantar", "retroceder", "ir_a"].includes(acc)) {
    const s = Number(a.segundos);
    if (acc === "ir_a" && (a.segundos === undefined || a.segundos === null || !Number.isFinite(s))) throw new Error("Dime a qué segundo.");
    args.segundos = Number.isFinite(s) ? Math.max(0, Math.min(10800, Math.round(s))) : 10;
  }
  if (acc === "dormir") { const m = Number(a.minutos); args.minutos = Number.isFinite(m) ? Math.max(0, Math.min(180, Math.round(m))) : 30; }
  if (acc === "velocidad") { const v = Number(a.velocidad); if (![0.5, 0.75, 1, 1.25, 1.5, 2].includes(v)) throw new Error("Velocidades: 0.5, 0.75, 1, 1.25, 1.5 o 2."); args.velocidad = v; }
  return args;
}
export const listaSeries = (l) => l.map(linea).join("\n");
export function contarAnime(r, donde) {
  if (r.elegir) return "Hay más de una posible; no abrí nada. Si por lo que pidió es evidente cuál es (p. ej. la que está saliendo ahora), vuelve a llamar con su serie; si no, pregúntale:\n" + listaSeries(r.elegir);
  return `Abriendo en ${donde}: ${r.titulo}.${r.sin_doblaje ? " Ojo: este capítulo no está doblado, va subtitulado." : ""}`;
}
export function contarEstado(r, donde) {
  if (!r.viendo) return `No hay nada puesto en Mochi Play ${donde}.`;
  const p = [`${r.titulo}${r.en_vivo ? " (en vivo)" : ""}`, r.pausado ? "en pausa" : r.cargando ? "cargando" : "reproduciendo"];
  if (r.dura_seg) p.push(`${hora(r.va_seg)} de ${hora(r.dura_seg)}`);
  if (r.audio) p.push(r.audio + (r.audio === "subtitulado" && r.tiene_doblado ? " (también está doblado)" : ""));
  if (r.hay_siguiente) p.push("hay siguiente");
  return p.join(" · ");
}
export function contarControl(args, r, donde) {
  const acc = args.accion;
  if (acc === "velocidad") return `Listo: ${r.titulo} a ${args.velocidad}×.`;
  if (acc === "dormir") return args.minutos ? `Listo: se pausa en ${args.minutos} minutos.` : "Temporizador apagado.";
  if (acc === "dormir_al_terminar") return "Listo: se pausa al terminar lo que ves.";
  return `Listo, en ${donde}: ${r.titulo || acc}${r.pausado ? " (en pausa)" : ""}.`;
}

const plano = (s) => String(s ?? "").normalize("NFD").replace(/\p{M}/gu, "").toLowerCase().replace(/[^a-z0-9]+/g, " ").trim();
/** El que se llama igual a lo pedido; si no hay, el primero (vienen con los favoritos adelante). «EnerGeek» no es «EnerGeek FAN». */
export const mejorCanal = (l, q) => l.find((x) => plano(x.nombre) === plano(q)) || l[0];

export const herramientas = [
  { name: "player_estado", title: "Qué se ve en Mochi Play (celular)",
    description: "Dice qué se está viendo en Mochi Play en el CELULAR: título, minuto, si está en pausa, el audio y si hay capítulo siguiente.",
    inputSchema: { type: "object", properties: {} } },
  { name: "player_ver_anime", title: "Ver anime en el celular",
    description: "Pone un capítulo de anime en Mochi Play en el CELULAR. Sin capitulo, pone el último que salió de la temporada más nueva. Si el número existe en varias temporadas, no abre nada y las lista para elegir (después pasa serie). Con temporada o en_que_voy usa su biblioteca de Mochi Play para saber cuál es.",
    inputSchema: { type: "object", properties: PROPS_ANIME_CELULAR } },
  { name: "player_buscar_anime", title: "Buscar anime en el celular",
    description: "Busca un anime sin abrir nada: temporadas, en qué capítulo va y su fecha de estreno.",
    inputSchema: { type: "object", required: ["nombres"], properties: { nombres: NOMBRES } } },
  { name: "player_anime_nuevo", title: "Capítulos de anime recién salidos",
    description: "Los últimos capítulos de anime que salieron. Sirve para «¿qué anime salió hoy?».",
    inputSchema: { type: "object", properties: {} } },
  { name: "player_canales", title: "Canales IPTV del celular",
    description: "Lista los canales IPTV de Mochi Play en el CELULAR sin cambiar nada: sin buscar, los favoritos; con buscar, los que tienen ese nombre (máx. 20).",
    inputSchema: { type: "object", properties: { buscar: { type: "string", maxLength: 40 } } } },
  { name: "player_ver_canal", title: "Poner un canal IPTV en el celular",
    description: "Pone un canal IPTV en Mochi Play en el CELULAR, por id (de player_canales) o por nombre (el primero que calce, favoritos primero).",
    inputSchema: { type: "object", properties: { id: { type: "string" }, buscar: { type: "string", maxLength: 40, description: "Nombre del canal." } } } },
  { name: "player_seguir", title: "Seguir viendo en el celular",
    description: "Abre lo último que Nacho vio en Mochi Play en el CELULAR, donde quedó; o, con buscar, lo que calce de su historial.",
    inputSchema: { type: "object", properties: { buscar: { type: "string", maxLength: 60 } } } },
  { name: "player_control", title: "Controlar Mochi Play (celular)",
    description: "Maneja lo que se está viendo en Mochi Play en el CELULAR: pausa, seguir, siguiente o anterior (capítulo o canal), adelantar, retroceder, ir_a un minuto, cambiar el audio a doblado o subtitulado, o el temporizador para dormir (dormir con minutos; 0 lo apaga; dormir_al_terminar), saltar el opening o ending que está sonando, o la velocidad.",
    inputSchema: { type: "object", required: ["accion"], properties: PROPS_CONTROL } },
  { name: "player_avisarme", title: "Avisar capítulos nuevos de un anime",
    description: "Activa (o quita, con activar=false) el aviso en el celular cuando salga un capítulo nuevo de un anime en emisión: «avísame cuando salga X».",
    inputSchema: { type: "object", properties: { nombres: NOMBRES, serie: { type: "string", maxLength: 120 }, activar: { type: "boolean" } } } },
  { name: "player_viendo", title: "Qué está viendo Nacho (Mochi Play)",
    description: "Las series que Nacho tiene en «Viendo» en su biblioteca de Mochi Play (celular): en qué capítulo va, cuántos tiene y cuándo sale el siguiente. Para «¿qué estoy viendo?» o «¿en qué voy de X?».",
    inputSchema: { type: "object", properties: {} } },
  { name: "player_proximos", title: "Qué sale pronto de lo que sigue Nacho",
    description: "Capítulos que salen en los próximos días (1 a 14, por defecto 7) de las series de la biblioteca de Mochi Play: «¿qué sale esta semana?».",
    inputSchema: { type: "object", properties: { dias: { type: "integer", minimum: 1, maximum: 14 } } } },
  { name: "player_marcar", title: "Marcar un capítulo como visto (Mochi Play)",
    description: "Marca hasta un capítulo como visto en la biblioteca de Mochi Play: «marca el 8 de X». Solo sube: nunca baja ni borra. La serie tiene que estar en su biblioteca. Pasa en nombres los títulos reales (español, inglés y japonés en letras latinas); temporada solo si la dijo (1 = la primera).",
    inputSchema: { type: "object", required: ["capitulo"], properties: { nombres: NOMBRES, temporada: { type: "integer", minimum: 1, maximum: 50 }, capitulo: { type: "integer", minimum: 1, maximum: 3000 } } } },
  { name: "player_gustos", title: "Sonido y subtítulos de Mochi Play",
    description: "Volumen estable (empareja lo fuerte y lo bajo) y aspecto de los subtítulos en Mochi Play del CELULAR. Sin argumentos, dice cómo están. Los subtítulos pegados a la imagen no cambian.",
    inputSchema: { type: "object", properties: PROPS_GUSTOS } },
  { name: "player_descargar", title: "Descargar un capítulo en el celular",
    description: "Pone UN capítulo de anime en la cola de descargas de Mochi Play en el CELULAR, para verlo sin internet. Baja con Wi-Fi. Una temporada entera se pide en la app.",
    inputSchema: { type: "object", required: ["capitulo"], properties: { nombres: NOMBRES, serie: PROPS_ANIME.serie, capitulo: { type: "integer", minimum: 1, maximum: 5000 } } } },
  { name: "player_descargas", title: "Descargas de Mochi Play",
    description: "Qué hay descargado o bajando en Mochi Play del CELULAR. Con pausar true o false, pausa o sigue todas. No borra: eso se hace en la app.",
    inputSchema: { type: "object", properties: { pausar: { type: "boolean" } } } },
  { name: "player_cartelera", title: "Cartelera del cine (Muvix)",
    description: "Qué películas hay en cartelera en Muvix, con sus funciones, las preventas y los próximos estrenos.",
    inputSchema: { type: "object", properties: {} } },
];

export const instrucciones = "Mochi Play en el CELULAR: 'ponme el último capítulo de X' → player_ver_anime sin capitulo; 'el capítulo 5 de X' → con capitulo; '¿qué anime salió?' → player_anime_nuevo; 'pon el canal X en el celular' → player_ver_canal; 'sigue con lo que veía en Mochi Play del celular' → player_seguir; 'descarga el 5 de X' → player_descargar; 'los subtítulos más grandes' o 'empareja el volumen' → player_gustos; pausa, siguiente, adelantar 'ponlo doblado', 'salta el opening' o 'más rápido' → player_control; 'avísame cuando salga X' → player_avisarme; '¿qué hay en cartelera?' → player_cartelera (no importa el lugar). " +
  "Los apodos los traduces tú a títulos reales en nombres, con el japonés en letras latinas primero ('la Mao' → Kusuriya no Hitorigoto); si no estás segura de qué serie es, pregunta. Usa player_* cuando diga 'en el celular', 'en el teléfono' o 'aquí', o si pide anime sin decir dónde y no hay ninguna tele encendida; en la tele, player_ver_anime_tele y player_control_tele.";

export async function usar(nombre, a, ctx) {
  a = a || {};
  switch (nombre) {
    case "player_estado": return contarEstado(await pedir(ctx, "estado"), "del celular");
    case "player_buscar_anime": {
      const n = nombresDe(a);
      if (!n.length) throw new Error("Dime el nombre del anime.");
      const l = (await pedir(ctx, "buscar_anime", { nombres: n })).series || [];
      return l.length ? l.map(linea).join("\n") : "No lo encontré. Prueba con el nombre japonés en letras latinas.";
    }
    case "player_ver_anime": return contarAnime(await pedir(ctx, "ver_anime", argsAnimeCelular(a)), "el celular");
    case "player_anime_nuevo": {
      const l = (await pedir(ctx, "anime_nuevo")).capitulos || [];
      return l.length ? l.map((x) => `${x.titulo} — capítulo ${x.capitulo} · serie: ${x.serie}`).join("\n") : "No hay capítulos nuevos.";
    }
    case "player_canales": {
      const l = (await pedir(ctx, "canales", { buscar: texto(a.buscar, 40) })).canales || [];
      if (!l.length) return a.buscar ? "No hay un canal con ese nombre en las listas del celular." : "No hay canales favoritos en el celular.";
      return l.map((x) => `${x.favorito ? "★ " : ""}${x.nombre}${x.grupo ? " · " + x.grupo : ""} · id: ${x.id}`).join("\n");
    }
    case "player_ver_canal": {
      let id = a.id ? String(a.id) : "";
      if (id && !/^c[0-9a-f]{16}$/.test(id)) throw new Error("Id inválido: sale de player_canales.");
      if (!id) {
        const q = texto(a.buscar, 40);
        if (!q) throw new Error("Dime qué canal (buscar) o pasa un id de player_canales.");
        const l = (await pedir(ctx, "canales", { buscar: q })).canales || [];
        if (!l.length) throw new Error("No hay un canal con ese nombre en las listas del celular.");
        id = mejorCanal(l, q).id;
      }
      return `Abriendo en el celular: ${(await pedir(ctx, "ver", { id })).titulo}.`;
    }
    case "player_seguir": {
      const l = ((await pedir(ctx, "recientes")).recientes || []).filter((x) => ID.test(x.id));
      const q = plano(texto(a.buscar, 60));
      const x = q ? l.find((y) => plano(y.titulo).includes(q)) : l.find((y) => y.tipo === "video") || l[0];
      if (!x) throw new Error(q ? "Eso no está en el historial de Mochi Play del celular." : "Todavía no hay nada en el historial del celular.");
      await pedir(ctx, "ver", { id: x.id });
      return `Siguiendo en el celular: ${x.titulo}${x.quedaste_min ? ` (iba en el minuto ${x.quedaste_min})` : ""}.`;
    }
    case "player_control": {
      const args = argsControl(a);
      return contarControl(args, await pedir(ctx, "control", args), "el celular");
    }
    case "player_avisarme": {
      const args = { activar: a.activar !== false }, n = nombresDe(a);
      if (a.serie) { if (!SERIE.test(String(a.serie))) throw new Error("Serie inválida: sale de player_buscar_anime."); args.serie = String(a.serie); }
      else if (n.length) args.nombres = n; else throw new Error("Dime de qué anime.");
      const r = await pedir(ctx, "avisarme", args);
      if (r.elegir) return "Hay más de una posible; no activé nada. Vuelve a llamar con su serie:\n" + r.elegir.map(linea).join("\n");
      return r.activo ? `Listo: te aviso en el celular cuando salga un capítulo de ${r.titulo}.` : `Ya no te aviso de ${r.titulo}.`;
    }
    case "player_viendo": {
      const l = (await pedir(ctx, "guia_viendo")).viendo || [];
      if (!l.length) return "No tienes nada en «Viendo» en Mochi Play.";
      return "En Mochi Play estás viendo:\n" + l.map((x) => `- ${x.titulo}: vas en el ${x.vas_en}${x.total ? " de " + x.total : ""}`
        + (Number.isInteger(x.te_toca) ? ` · te toca el ${x.te_toca}` : "")
        + (x.siguiente_sale ? ` (el ${x.siguiente_numero ?? "siguiente"} sale ${new Date(x.siguiente_sale).toLocaleString("es-CL", { timeZone: "America/Santiago", weekday: "long", day: "numeric", hour: "2-digit", minute: "2-digit" })})` : "")).join("\n");
    }
    case "player_proximos": {
      const dias = Number.isInteger(a.dias) ? Math.max(1, Math.min(14, a.dias)) : 7;
      const l = (await pedir(ctx, "guia_proximos", { dias })).proximos || [];
      if (!l.length) return `No sale nada de tu biblioteca en los próximos ${dias} días.`;
      return l.map((x) => `- ${x.titulo}${x.capitulo ? " · capítulo " + x.capitulo : ""}: ${new Date(x.sale).toLocaleString("es-CL", { timeZone: "America/Santiago", weekday: "long", day: "numeric", hour: "2-digit", minute: "2-digit" })}`).join("\n");
    }
    case "player_marcar": {
      const n = nombresDe(a);
      if (!n.length) throw new Error("Dime de qué anime.");
      if (!Number.isInteger(a.capitulo) || a.capitulo < 1 || a.capitulo > 3000) throw new Error("Falta el capítulo.");
      const args = { nombres: n, capitulo: a.capitulo };
      if (a.temporada !== undefined) { if (!Number.isInteger(a.temporada) || a.temporada < 1 || a.temporada > 50) throw new Error("Temporada no válida."); args.temporada = a.temporada; }
      const r = await pedir(ctx, "guia_marcar", args);
      return r.ya_estaba ? `${r.titulo} ya estaba en el ${r.vas_en} o más: no cambié nada.` : `Listo: ${r.titulo} quedó en el capítulo ${r.vas_en}.`;
    }
    case "player_gustos": {
      const r = await pedir(ctx, "gustos", argsGustos(a));
      return `Mochi Play en el celular: volumen estable ${r.volumen_estable ? "encendido" : "apagado"}; subtítulos ${r.tamano}, ${r.fondo} fondo, ${r.altura === "arriba" ? "más arriba" : "abajo"}.`;
    }
    case "player_descargar": {
      const r = await pedir(ctx, "descargar", argsDescargar(a));
      if (r.elegir) return "Hay más de una posible; no descargué nada. Vuelve a llamar con su serie:\n" + listaSeries(r.elegir);
      return r.ya_estaba ? `${r.titulo} ya estaba en las descargas.` : `A la cola de descargas: ${r.titulo}. Baja con Wi-Fi.`;
    }
    case "player_descargas": {
      const r = a.pausar === undefined ? await pedir(ctx, "descargas") : await pedir(ctx, "descargas_pausar", { pausar: a.pausar === true });
      const l = r.descargas || [], como = { lista: "lista", bajando: "bajando", cola: "en la cola", pausada: "en pausa", fallo: "falló" };
      if (!l.length) return "No hay descargas en Mochi Play.";
      return `${(r.usados_mb / 1024).toFixed(1)} GB de ${r.tope_gb} GB.\n` + l.map((x) => `- ${texto(x.titulo, 100)}: ${como[x.estado] || "?"}${x.estado !== "lista" && x.porciento ? ` ${x.porciento} %` : ""}${x.motivo ? " · " + texto(x.motivo, 80) : ""}`).join("\n");
    }
    case "player_cartelera": {
      const r = await pedir(ctx, "cartelera"), l = r.cartelera || [], p = r.proximamente || [];
      if (!l.length && !p.length) return "No pude leer la cartelera de Muvix.";
      return `En cartelera (${r.cine}):\n` + l.map((x) => `- ${x.titulo}${x.preventa ? " (preventa)" : ""}${x.funciones ? ": " + x.funciones : ""}`).join("\n")
        + (p.length ? "\nPróximamente:\n" + p.slice(0, 12).map((x) => `- ${x.titulo} (${x.estreno})`).join("\n") : "");
    }
  }
  return undefined;
}
