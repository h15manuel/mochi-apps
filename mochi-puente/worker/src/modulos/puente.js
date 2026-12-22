// Módulo base: el estado del puente y de cada módulo en el celular.
export const herramientas = [
  { name: "estado_puente", title: "Estado del puente",
    description: "Dice si el celular está conectado y qué módulos (apps) están en línea: Mochy Music, Mochi Tube, Mochi TV (teles) y TMPlayer. Úsala si algo falla o si Nacho pregunta si el puente anda. Las teles conectadas directo se ven con teles.",
    inputSchema: { type: "object", properties: {} }, annotations: { readOnlyHint: true } },
];
export const instrucciones = "Si una herramienta del celular falla, revisa estado_puente.";
export async function usar(nombre, a, ctx) {
  if (nombre !== "estado_puente") return undefined;
  let d;
  try { d = await ctx.pedir("info"); } catch (e) { return "El celular no está conectado: " + e.message; }
  const marca = { en_linea: "en línea", aviso: "con aviso", fuera: "fuera de línea" };
  return `Celular conectado (Mochi Puente ${d.version}).\n` +
    (d.modulos || []).map((m) => `• ${m.nombre}: ${marca[m.estado] || m.estado} — ${m.detalle}`).join("\n");
}
