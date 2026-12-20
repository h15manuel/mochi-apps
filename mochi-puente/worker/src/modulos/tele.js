// Módulo Mochi TV: Claude maneja las teles de Nacho (Mochi Hija). Dos caminos con la misma forma:
//  • directo (1.2): la tele está conectada sola a Cloudflare con un boleto firmado por Mochi TV (docs/PUENTE-DIRECTO.md).
//    Solo comandos: nada de teclas ni capturas por este camino.
//  • celular: Mochi Puente → Mochi TV → la tele, por Wi-Fi o Telegram (como antes). Respaldo cuando no hay directo.
// Lista cerrada de uso diario: Mochi TV y la Hija la vuelven a revisar. Nunca claves, vincular, instalar ni ajustes.
const TECLAS = ["home", "back", "up", "down", "left", "right", "select", "volume_up", "volume_down", "mute", "play_pause", "media_next", "media_previous"];
const tele = { tele: { type: "string", description: "Nombre de la tele (de la herramienta teles). Si no se da, la tele por defecto." } };
// lo que se puede pedir por el camino directo (la Hija lo vuelve a filtrar con PUENTE_DIRECTO_OK)
const DIRECTO_OK = new Set(["state", "open", "open_kick", "open_url", "open_app", "apps", "tv_on", "tv_off", "tv_volume", "media_volume", "brightness", "toggle", "resume_auto"]);

export const herramientas = [
  { name: "teles", title: "Ver las teles", description: "Lista las teles: las conectadas directo (y cuál es la por defecto) y las que maneja Mochi TV desde el celular.",
    inputSchema: { type: "object", properties: {} }, annotations: { readOnlyHint: true } },
  { name: "estado_tele", title: "Estado de una tele", description: "Cómo está una tele: qué directo tiene, automático, temperatura, memoria, llave y versión de Mochi Hija.",
    inputSchema: { type: "object", properties: { ...tele } }, annotations: { readOnlyHint: true } },
  { name: "captura_tele", title: "Captura de la tele", description: "Foto de lo que muestra la tele ahora.",
    inputSchema: { type: "object", properties: { ...tele } }, annotations: { readOnlyHint: true } },
  { name: "abrir_en_tele", title: "Abrir algo en la tele",
    description: "Abre en la tele un canal de Twitch (canal), un canal de Kick (kick), un enlace de YouTube, YouTube Music, Twitch o Pluto TV (enlace) o una app instalada (paquete, de apps_tele).",
    inputSchema: { type: "object", properties: { ...tele, canal: { type: "string" }, kick: { type: "string" }, enlace: { type: "string" }, paquete: { type: "string" } } } },
  { name: "apps_tele", title: "Apps de la tele", description: "Apps instaladas en la tele (nombre y paquete) para abrir con abrir_en_tele.",
    inputSchema: { type: "object", properties: { ...tele } }, annotations: { readOnlyHint: true } },
  { name: "tecla_tele", title: "Tecla del control", description: "Aprieta una tecla del control de la tele: " + TECLAS.join(", ") + ". Con veces se repite (máx. 10).",
    inputSchema: { type: "object", required: ["tecla"], properties: { ...tele, tecla: { type: "string", enum: TECLAS }, veces: { type: "integer", minimum: 1, maximum: 10, default: 1 } } } },
  { name: "volumen_tele", title: "Volumen de la TV", description: "Deja el volumen de la TV (HDMI-CEC) en un nivel de 0 a 100.",
    inputSchema: { type: "object", required: ["nivel"], properties: { ...tele, nivel: { type: "integer", minimum: 0, maximum: 100 } } } },
  { name: "volumen_aparato", title: "Volumen del aparato", description: "Volumen del aparato (Mochi Hija: TV-Box, Chromecast o la propia tele) en porcentaje, sin abrir nada. Si la TV va por HDMI-CEC usa volumen_tele.",
    inputSchema: { type: "object", required: ["nivel"], properties: { ...tele, nivel: { type: "integer", minimum: 0, maximum: 100 } } } },
  { name: "brillo_tele", title: "Brillo de la pantalla", description: "Brillo de la pantalla en porcentaje, sin abrir Ajustes (en teles que lo permiten).",
    inputSchema: { type: "object", required: ["nivel"], properties: { ...tele, nivel: { type: "integer", minimum: 0, maximum: 100 } } } },
  { name: "encender_tele", title: "Prender la tele", description: "Prende la tele en la entrada de Mochi Hija.",
    inputSchema: { type: "object", properties: { ...tele } } },
  { name: "apagar_tele", title: "Apagar la tele", description: "Apaga la tele.", inputSchema: { type: "object", properties: { ...tele } } },
  { name: "automatico_tele", title: "Automático de Twitch", description: "Activa o desactiva el automático de Twitch (abre solo los directos de la lista), o lo reanuda.",
    inputSchema: { type: "object", required: ["accion"], properties: { ...tele, accion: { type: "string", enum: ["cambiar", "reanudar"] } } } },
];

export const instrucciones = "Mochi TV: si Nacho no dice qué tele, usa la por defecto (no preguntes). Para las teles usa teles, estado_tele, captura_tele, abrir_en_tele, tecla_tele, volumen_tele, volumen_aparato, brillo_tele, encender_tele y apagar_tele. Todo por comandos, sin abrir pantallas. No cambies lo que está viendo Nacho si no lo pidió.";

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
        s.now && s.now.channel ? "Directo: " + s.now.channel : (s.now && s.now.text) ? "Ahora: " + s.now.text : null,
        s.auto ? "Automático: " + (s.auto.enabled ? "activado" : "desactivado") : null,
        s.temp && s.temp.history && s.temp.history.length ? "Temperatura: " + Math.round(s.temp.history[s.temp.history.length - 1][1]) + " °C" : null,
        sys.ram_free_mb ? "RAM libre: " + sys.ram_free_mb + " MB" : null,
        "Llave: " + (sh.mode === "nucleo" ? "núcleo propio" : sh.mode || "?") + (sh.ok === false ? " (caída)" : ""),
        "Camino: " + (s.route === "wifi" ? "Wi-Fi" : s.route || "directo"),
      ];
      return partes.filter(Boolean).join("\n");
    }
    case "captura_tele": {
      const r = await ordenCelular(ctx, a, "shot");
      if (!r._jpg) throw new Error("La tele no mandó la captura");
      return { imagen: r._jpg, texto: "Captura de la tele" };
    }
    case "abrir_en_tele": {
      if (a.canal) return msg(await orden(ctx, a, "open", { channel: String(a.canal).replace(/^@/, "") }), "Abriendo " + a.canal);
      if (a.kick) return msg(await orden(ctx, a, "open_kick", { channel: String(a.kick) }), "Abriendo " + a.kick + " en Kick");
      if (a.enlace) {
        if (!/^https:\/\//.test(String(a.enlace))) throw new Error("Solo enlaces https");
        return msg(await orden(ctx, a, "open_url", { url: String(a.enlace) }), "Abriendo el enlace en la tele");
      }
      if (a.paquete) return msg(await orden(ctx, a, "open_app", { package: String(a.paquete) }), "Abriendo la app");
      throw new Error("Dime qué abrir: canal, kick, enlace o paquete");
    }
    case "apps_tele": {
      const r = await orden(ctx, a, "apps");
      return (r.apps || []).map((x) => "• " + (x.label || x.name || x.package) + " — " + (x.package || x.pkg)).join("\n") || "Sin apps.";
    }
    case "tecla_tele": {
      if (!TECLAS.includes(a.tecla)) throw new Error("Tecla desconocida");
      const n = Math.max(1, Math.min(10, parseInt(a.veces || 1, 10) || 1));
      const slot = await slotDe(ctx, a.tele);
      for (let i = 0; i < n; i++) await ordenCelular(ctx, a, "key", { key: a.tecla }, slot);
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
