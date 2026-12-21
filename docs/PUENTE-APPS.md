# Cómo se manejan las apps de la tele por comandos (registro de Puente)

Pedido de Nacho, 20/12/2026: Puente maneja las teles **solo con comandos** (un enlace o una orden), igual que
hoy con Mochy Music y Mochi Tube en el celular. Nada de teclas ni de mirar la pantalla.
Este archivo es el registro de **qué entiende cada app** y cómo se le habla. Se actualiza cada vez que se prueba algo.

Fuente: los filtros de intents reales de la TCL (`dumpsys package <app>`, 20/12) y el código abierto cuando lo hay.
Las apps se abren con `am start -a android.intent.action.VIEW -d <enlace> -p <paquete>` desde la Hija
(`Device.openUrl`), que ya existe.

## Resumen

| App (paquete) | Código abierto | Cómo se le habla | Estado |
|---|---|---|---|
| Twitch (`tv.twitch.android.app`) | No | `twitch://stream/<canal>` y `https://twitch.tv/<canal>` | ✅ ya lo usa la Hija (`open`) |
| Pluto TV (`tv.pluto.android`) | No | `https://pluto.tv/live-tv/<id de 24>` (con la app ya abierta) | ✅ ya lo usa la Hija (`openPluto`); falta buscar por nombre |
| SmartTube (`org.smarttube.stable`) | Sí (github.com/yuliskov/SmartTube) | `https://youtube.com/watch?v=<id>`, `youtu.be/<id>`, `youtube://search?q=` y `MEDIA_PLAY_FROM_SEARCH` | 🟡 hoy los enlaces de YouTube van a la app oficial; falta poder elegir SmartTube |
| Mochi Player (`com.casita.player`) | Nuestro | `VIEW` http/https/rtsp con tipo `application/x-mpegURL`, `dash+xml` o `video/*`; también `SEND text/plain` | 🟡 etapa 4 (HLS de redes sociales) |
| Mochy Music (`com.mochy.mochymusic`) | Nuestro | `https://music.youtube.com/watch?v=<id>` y `/playlist?list=` (VIEW); `MEDIA_PLAY_FROM_SEARCH`; además su control remoto HTTP firmado en 127.0.0.1 | 🟡 etapa 2 |
| Mochi Home (`com.casita.box`) | Nuestro | Solo en la TV‑Box (no está en la TCL) | — |

## Detalle por app

### Twitch
- Filtro: `VIEW`, esquema `twitch`, autoridades `stream`, `channel`, `video`, `clip`, `search`, `game`, `user`,
  `browse`, `home`.
- La Hija ya abre canales con `open` (comprueba después que el video arrancó). Los enlaces `twitch.tv/<canal>` se
  convierten a esa orden.
- Para etapa 2: `search` de la Hija busca canales en vivo (API de Twitch con la sesión de la tele).

### Pluto TV
- Filtros: `plutotv://live-tv/...`, `plutotv://pluto.tv/...` y `https://pluto.tv/` con rutas `/live-tv`,
  `/on-demand`, `/watch`, `/search`, `/movies`, `/shows`…
- **Probado:** solo funciona `https://pluto.tv/live-tv/<id de 24 hex>`; por nombre (`slug`) no. Si la app arranca en
  frío ignora el enlace: la Hija primero la abre, espera y luego manda el enlace (`Device.openPluto`).
- **Buscar canal por nombre** («pon South Park»): la lista pública `api.pluto.tv/v2/channels` da `_id`, `name`,
  `slug`, `number` y lo que está dando ahora. La lista **depende del país de la IP** (desde Sudamérica sale la de
  Latinoamérica: «Comedy Central South Park» = `609ae5cd48d3200007b0a98e`, más «South Park: Colección
  Cartman/Kenny/Stan/Kyle»). Por eso la búsqueda la hace **la Hija** (está en el país correcto), no Cloudflare:
  orden nueva `pluto_find {q}` → lista corta de canales; después `open_url` con el id.

### SmartTube (código abierto)
- Filtros: `VIEW` y `MEDIA_PLAY_FROM_SEARCH` con `https://(www.|m.)youtube.com/...`, `youtu.be/...`,
  `youtube://search`, `youtube://play`, `vnd.youtube:`; `SEND text/plain` (compartir un enlace).
- Para etapa 2: opción por tele «YouTube con SmartTube» → `Device.appFor` manda los enlaces de YouTube a
  `org.smarttube.stable` en vez de `com.google.android.youtube.tv`. La búsqueda de videos la hace Cloudflare
  (`youtube.js`, igual que Mochi Tube) y a la tele solo le llega el enlace del video.

### Mochy Music
- Filtros: `VIEW` de `music.youtube.com` / `youtube.com` con `/watch`, `/playlist`, `/channel/`, `/browse/`…;
  `MEDIA_PLAY_FROM_SEARCH`; `SEND` de audio y texto.
- **Camino simple (etapa 2):** Cloudflare busca la canción (`ytmusic.js`, ya existe) → a la tele llega
  `https://music.youtube.com/watch?v=<id>` con paquete `com.mochy.mochymusic` → suena.
- **Camino completo (después):** Mochy tiene un control remoto HTTP en 127.0.0.1 con dispositivos vinculados y
  llamadas firmadas (lo usa Mochi Puente en el celular: cola, siguiente, me gusta…). La Hija podría vincularse
  como dispositivo igual que Mochi Puente. Solo si hace falta más que «poner una canción».

### Mochi Player (HLS)
- Filtros: `VIEW` http/https/rtsp con tipos `video/*`, `application/x-mpegURL`, `application/vnd.apple.mpegurl`,
  `application/dash+xml`; `SEND text/plain`.
- Etapa 4: cuando se consiga el enlace directo `.m3u8` de un video o vivo de redes sociales, se abre aquí con el
  tipo correcto (`am start -a VIEW -d <url> -t application/x-mpegURL -p com.casita.player`).

## Lo que ya hace la Hija con un enlace (`open_url`)
`Device.appFor(url)`: `music.youtube.com` → YouTube Music oficial; `youtube.com`/`youtu.be` → YouTube oficial;
`pluto.tv` → Pluto; `twitch.tv` → Twitch; `kick.com` → Kick. Cualquier otro dominio se rechaza.
Etapa 2 agrega: elegir SmartTube / Mochy Music como destino y `pluto_find`.

## TMPlayer por comandos (21/12/2026, Hija 3.7 / conector 1.4)

Fuente: código de TMPlayer (github.com/dracu-lah/TMPlayer, `MainActivity`, `WatchNextPublisher`, `TvChannelsPublisher`,
`LauncherShortcuts`). Lo que TMPlayer acepta desde afuera:

| Qué | Cómo | Uso en Puente |
|---|---|---|
| Video de un post | `VIEW https://t.me/<canal>/<n>` (también `tg://resolve`, `tg://privatepost`) | `telegram_tele {enlace}` |
| Reproducir directo un video | `com.tmplayer.action.PLAY_FROM_HOME` + `wn_chat`, `wn_message`, `wn_file` (+ título y chat) a `MainActivity` (exportada; respeta bloqueo de app e infantil) | `seguir_viendo_tele` (Hija `tmplayer poner`) |
| «Seguir viendo» / «Recién agregados» | Tarjetas en el TvProvider de Android TV (`watch_next_program`, `preview_program`) con título, chat, cuándo y la orden de arriba | Hija `tmplayer lista` (`content query`) |
| Abrir secciones | `MainActivity` con `com.tmplayer.extra.OPEN` = `continue`, `search`, `downloads`; `com.tmplayer.extra.OPEN_CHAT` (long) abre un chat | `continue` como respaldo |
| Búsqueda por voz | No tiene (`docs/FEATURES.md`: «no voice search») | La hace Claude |

Para canales **públicos**, el conector lee la vista web `https://t.me/s/<canal>` (y `?q=` para buscar): posts con
video, texto, fecha y duración (`tgcanal.js`). Así «pon el capítulo de hoy de Mao» = `telegram_tele {canal, buscar}`
→ el post más nuevo con video que calce → TMPlayer lo reproduce. Canales privados: solo por «Seguir viendo».

Comandos de voz que quedan naturales:
- «Pon el último video que puse» / «sigue con lo que estaba viendo» → `seguir_viendo_tele`.
- «Sigue con Mao» → `seguir_viendo_tele {buscar: "Mao"}`.
- «Pon el capítulo de hoy de Mao» → `telegram_tele {canal, buscar: "Mao"}` (si no sabe el canal, Claude lo pregunta una vez).
- «¿Salió el capítulo nuevo de X?» → `videos_telegram {canal, buscar}` (no toca la tele).

Requisito: TMPlayer marcado en «Apps que Claude puede abrir» de Mochi TV (parte apagado).
Por probar en la TCL: que el núcleo (shell) pueda leer el TvProvider (`content query`); si la tele no deja, la Hija
responde «no deja leer» y el conector abre TMPlayer en «Seguir viendo» como respaldo.
