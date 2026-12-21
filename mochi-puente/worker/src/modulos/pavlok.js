// Módulo Mochi Pavlok (celular): la pulsera Pavlok de Nacho. La IA ve el estado, las alarmas y las reglas, manda una
// vibración o un pitido, detiene la alarma que suena y pausa los avisos. NUNCA zap: no existe herramienta para eso, aquí
// se rechaza y la app también lo rechaza. Todo va por la op "app" a una tabla fija del celular (App.java); Mochi Pavlok
// lo vuelve a revisar y lo puedes apagar en Mochi Pavlok › Ajustes › «Permitir que la IA controle esta app».
const pedir = (ctx, metodo, args) => ctx.pedir("app", args ? { app: "pavlok", metodo, args } : { app: "pavlok", metodo });
const entero = (v, min, max, def) => { const n = Math.round(Number(v)); return Number.isFinite(n) ? Math.max(min, Math.min(max, n)) : def; };

export const herramientas = [
  { name: "pavlok_estado", title: "Estado de la pulsera Pavlok",
    description: "Dice si la pulsera Pavlok de Nacho está conectada, su batería, si los avisos están en pausa y si suena una alarma.",
    inputSchema: { type: "object", properties: {} } },
  { name: "pavlok_alarmas", title: "Alarmas de la pulsera Pavlok",
    description: "Lista las alarmas (despertador) de Mochi Pavlok: hora, días, si está activa y su intensidad. Solo lectura: las alarmas se cambian en la app.",
    inputSchema: { type: "object", properties: {} } },
  { name: "pavlok_reglas", title: "Reglas de avisos de la pulsera Pavlok",
    description: "Lista las reglas de Mochi Pavlok (qué app manda qué aviso a la pulsera). Solo lectura.",
    inputSchema: { type: "object", properties: {} } },
  { name: "pavlok_avisar", title: "Vibrar o pitar la pulsera Pavlok",
    description: "Manda a la pulsera Pavlok una vibración o un pitido (para recordarle algo a Nacho o encontrar la pulsera). Nunca zap.",
    inputSchema: { type: "object", required: ["tipo"], properties: {
      tipo: { type: "string", enum: ["vibrar", "pitido"] },
      intensidad: { type: "integer", minimum: 5, maximum: 100, description: "Porcentaje, 50 si no dice." },
      veces: { type: "integer", minimum: 1, maximum: 5, description: "Repeticiones, 1 si no dice." } } } },
  { name: "pavlok_detener", title: "Detener la alarma de la pulsera Pavlok",
    description: "Detiene la alarma que está sonando en la pulsera Pavlok.",
    inputSchema: { type: "object", properties: {} } },
  { name: "pavlok_pausar_avisos", title: "Pausar o reanudar los avisos de la pulsera Pavlok",
    description: "pausa=true: las notificaciones dejan de mandar avisos a la pulsera (el despertador sigue). pausa=false: vuelven.",
    inputSchema: { type: "object", required: ["pausa"], properties: { pausa: { type: "boolean" } } } },
];

export const instrucciones = "Mochi Pavlok (pulsera): pavlok_estado, pavlok_alarmas y pavlok_reglas para mirar; pavlok_avisar (solo vibrar o pitido, nunca zap) para recordarle algo a Nacho o encontrar la pulsera; pavlok_detener para callar la alarma; pavlok_pausar_avisos para pausar o reanudar los avisos.";

export async function usar(nombre, a, ctx) {
  switch (nombre) {
    case "pavlok_estado": {
      const r = await pedir(ctx, "estado");
      if (!r.conectada) return `La pulsera ${r.nombre || "Pavlok"} no está conectada.${r.pausa ? " Avisos en pausa." : ""}`;
      return `Pulsera ${r.nombre || "Pavlok"} conectada · batería ${r.bateria >= 0 ? r.bateria + " %" : "?"}${r.pausa ? " · avisos en pausa" : ""}${r.sonando ? " · ¡alarma sonando!" : ""}.`;
    }
    case "pavlok_alarmas": {
      const r = await pedir(ctx, "alarmas");
      const l = r.alarmas || [];
      if (!l.length) return "No hay alarmas en Mochi Pavlok.";
      return l.map((x) => `${x.hora} ${x.dias || ""}${x.nombre ? " «" + x.nombre + "»" : ""} · ${x.activa ? "activa" : "apagada"} · vib ${x.vibracion} % · pitido ${x.pitido} %${x.zap ? " · zap " + x.zap + " %" : ""}`).join("\n");
    }
    case "pavlok_reglas": {
      const r = await pedir(ctx, "reglas");
      const l = r.reglas || [];
      if (!l.length) return "No hay reglas en Mochi Pavlok.";
      return l.map((x) => `${x.app} → ${x.tipo} ${x.intensidad} % ×${x.veces} · ${x.activa ? "activa" : "apagada"}`).join("\n");
    }
    case "pavlok_avisar": {
      const tipo = String(a.tipo || "");
      if (tipo !== "vibrar" && tipo !== "pitido") throw new Error("Solo puedo mandar vibrar o pitido (nunca zap).");
      const r = await pedir(ctx, "avisar", { tipo, intensidad: entero(a.intensidad, 5, 100, 50), veces: entero(a.veces, 1, 5, 1) });
      return `Listo: ${r.enviado || tipo} en la pulsera.`;
    }
    case "pavlok_detener": {
      const r = await pedir(ctx, "detener");
      return r.detenida ? "Alarma detenida." : "No había una alarma sonando (o la pulsera no respondió).";
    }
    case "pavlok_pausar_avisos": {
      if (typeof a.pausa !== "boolean") throw new Error("Dime pausa=true o pausa=false.");
      await pedir(ctx, "pausar", { pausa: a.pausa });
      return a.pausa ? "Avisos de la pulsera en pausa (el despertador sigue)." : "Avisos de la pulsera activos de nuevo.";
    }
  }
  return undefined;
}
