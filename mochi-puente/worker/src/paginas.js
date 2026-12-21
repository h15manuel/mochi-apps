// Conector 1.7: metadatos OAuth (RFC 9728 y RFC 8414) y las páginas que ve Nacho al conectar una IA nueva.
// La página no tiene botones: solo muestra el código y espera a que Nacho apruebe en la app Mochi Puente del celular.
export const CORS = { "access-control-allow-origin": "*", "access-control-allow-methods": "GET, POST, OPTIONS",
  "access-control-allow-headers": "authorization, content-type, mcp-protocol-version", "access-control-max-age": "86400" };

export const metadatosRecurso = (origen) => ({
  resource: origen + "/mcp", authorization_servers: [origen], bearer_methods_supported: ["header"],
  scopes_supported: ["mochi"], resource_name: "Mochi Puente",
});

export const metadatosServidor = (origen) => ({
  issuer: origen,
  authorization_endpoint: origen + "/authorize",
  token_endpoint: origen + "/token",
  registration_endpoint: origen + "/register",
  response_types_supported: ["code"],
  grant_types_supported: ["authorization_code", "refresh_token"],
  code_challenge_methods_supported: ["S256"],
  token_endpoint_auth_methods_supported: ["none", "client_secret_post", "client_secret_basic"],
  scopes_supported: ["mochi"],
  service_documentation: origen + "/",
});

const esc = (s) => String(s ?? "").replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[c]);

const ESTILO = `body{margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;background:#000;color:#fff;
font:16px/1.45 system-ui,-apple-system,"Segoe UI",Roboto,sans-serif}main{max-width:420px;margin:24px;padding:28px;border-radius:26px;background:#141416}
h1{margin:0 0 6px;font-size:28px;letter-spacing:-.02em}p{color:#9a9aa0;margin:10px 0}b{color:#fff}
.codigo{margin:18px 0;padding:16px;border-radius:18px;background:#222225;text-align:center;font:600 40px/1 ui-monospace,monospace;
letter-spacing:.12em;color:#f4a7c3}.estado{color:#fbbf24}.mal{color:#f87171}.bien{color:#4ade80}small{color:#5e5e62}`;

function pagina(cuerpo, status, extra = {}, nonce = "") {
  const csp = `default-src 'none'; style-src 'unsafe-inline'; connect-src 'self'; ${nonce ? `script-src 'nonce-${nonce}'; ` : ""}frame-ancestors 'none'; base-uri 'none'; form-action 'none'`;
  return new Response(`<!doctype html><html lang="es"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<meta name="referrer" content="no-referrer"><title>Mochi Puente</title><style>${ESTILO}</style></head><body><main>${cuerpo}</main></body></html>`,
  { status, headers: { "content-type": "text/html; charset=utf-8", "cache-control": "no-store", "content-security-policy": csp,
    "x-frame-options": "DENY", "referrer-policy": "no-referrer", ...extra } });
}

export const paginaError = (texto, status = 400) =>
  pagina(`<h1>Mochi Puente</h1><p class="mal">${esc(texto)}</p>`, status);

/** s: la solicitud (id, codigo, ia, cliente, host, celular). nav: valor de la cookie que ata la página a este navegador. */
export function paginaAutorizar(s, nav) {
  const nonce = crypto.randomUUID().replace(/-/g, "");
  const quien = s.cliente && s.cliente.toLowerCase() !== String(s.ia).toLowerCase() ? `${esc(s.ia)} <small>(${esc(s.cliente)})</small>` : esc(s.ia);
  const cuerpo = `<h1>Mochi Puente</h1>
<p><b>${quien}</b> quiere usar tus apps y tus teles.</p>
<p>Abre <b>Mochi Puente</b> en tu celular y aprueba la solicitud. Revisa que veas este mismo código:</p>
<div class="codigo">${esc(s.codigo.slice(0, 3))} ${esc(s.codigo.slice(3))}</div>
<p id="estado" class="estado">${s.celular ? "Esperando que la apruebes en el celular…" : "Mochi Puente no está conectado: abre la app en el celular (tienes 5 minutos)."}</p>
<p><small>Vuelve a ${esc(s.host)}. Si no fuiste tú quien conectó una IA, recházala en el celular.</small></p>
<script nonce="${nonce}">
(function(){var e=document.getElementById("estado"),id=${JSON.stringify(s.id)},fin=Date.now()+5*60*1000;
function ver(){fetch("/autorizar/estado?s="+encodeURIComponent(id),{credentials:"same-origin",cache:"no-store"}).then(function(r){return r.json()}).then(function(d){
if(d.estado==="aprobada"){e.className="bien";e.textContent="Aprobada. Volviendo…";location.replace(d.ir);return}
if(d.estado==="rechazada"){e.className="mal";e.textContent="Rechazada en el celular.";location.replace(d.ir);return}
if(d.estado==="vencida"||Date.now()>fin){e.className="mal";e.textContent="La solicitud venció. Vuelve a conectar desde la IA.";return}
setTimeout(ver,2000)}).catch(function(){setTimeout(ver,4000)})}
setTimeout(ver,1500)})();
</script>`;
  return pagina(cuerpo, 200, { "set-cookie": `mp_nav=${nav}; Path=/autorizar; Max-Age=600; HttpOnly; Secure; SameSite=Lax` }, nonce);
}
