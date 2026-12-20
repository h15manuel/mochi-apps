// Cómo se le muestran las canciones a Claude: texto corto y claro, no JSON.
export function mmss(seg) {
  if (!(seg >= 0)) return "?";
  seg = Math.round(seg);
  const h = Math.floor(seg / 3600), m = Math.floor((seg % 3600) / 60), s = seg % 60;
  return (h ? h + ":" + String(m).padStart(2, "0") : m) + ":" + String(s).padStart(2, "0");
}
export const artistas = (c) => (c.artists || []).map((a) => a.name).filter(Boolean).join(", ") || "artista desconocido";
export function linea(c, n) {
  const extra = [];
  if (c.duration > 0) extra.push(mmss(c.duration));
  if (c.album && c.album.title) extra.push("álbum " + c.album.title);
  if (c.plays != null) extra.push(c.plays + (c.plays === 1 ? " reproducción" : " reproducciones"));
  if (c.minutes != null) extra.push(c.minutes + " min escuchados");
  return `${n != null ? n + ". " : ""}${c.title || "(sin título)"} — ${artistas(c)}${extra.length ? " · " + extra.join(" · ") : ""} · id: ${c.id}`;
}
export const listado = (canciones, desde = 1) => (canciones.length ? canciones.map((c, i) => linea(c, desde + i)).join("\n") : "(ninguna)");
export const lim = (v, d) => Math.max(1, Math.min(500, parseInt(v ?? d, 10) || d));
