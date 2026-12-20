// Módulo Mochi TV: Claude maneja las teles de Nacho (Mochi Hija) a través de Mochi TV en el celular.
// El celular le pasa cada pedido a Mochi TV (solo apps con la llave mochi) y Mochi TV a la tele, por Wi-Fi o Telegram.
// Lista cerrada de uso diario: Mochi TV y la Hija la vuelven a revisar. Nunca claves, vincular, instalar ni ajustes.
const TECLAS = ["home", "back", "up", "down", "left", "right", "select", "volume_up", "volume_down", "mute", "play_pause", "media_next", "media_previous"];
const tele = { tele: { type: "string", description: "Nombre de la tele (de la herramienta teles). Si no se da, la elegida en Mochi TV." } };

export const herramientas = [
  { name: "teles", title: "Ver las teles", description: "Lista las teles que maneja Mochi TV (nombre de cada una).",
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

export const instrucciones = "Mochi TV: para las teles usa teles, estado_tele, captura_tele, abrir_en_tele, tecla_tele, volumen_tele, volumen_aparato, brillo_tele, encender_tele y apagar_tele. Todo por comandos, sin abrir pantallas. No cambies lo que está viendo Nacho si no lo pidió.";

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

async function orden(ctx, a, cmd, args = {}) {
  return ctx.pedir("tele", { slot: await slotDe(ctx, a.tele), cmd, args: JSON.stringify(args) });
}

const msg = (r, otro) => (r && r.message) || otro;

export async function usar(nombre, a, ctx) {
  switch (nombre) {
    case "teles": {
      const r = await ctx.pedir("teles");
      return (r.teles || []).map((t) => "• " + t.name).join("\n") || "Mochi TV no tiene teles.";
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
        "Camino: " + (s.route === "wifi" ? "Wi-Fi" : s.route || "?"),
      ];
      return partes.filter(Boolean).join("\n");
    }
    case "captura_tele": {
      const r = await orden(ctx, a, "shot");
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
      for (let i = 0; i < n; i++) await ctx.pedir("tele", { slot, cmd: "key", args: JSON.stringify({ key: a.tecla }) });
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
