# Protocolo Mochi TV (Mamá) ↔ Mochi Hija

**Versión del protocolo: 25**

Este archivo es el contrato entre las dos apps. Mochi TV (`com.mochi.twitch`, celular) decide qué pedir;
Mochi Hija (`com.mochi.twitch.tele`, Chromecast) es la única que toca la tele (ADB por Shizuku).
Si una función nueva necesita que la tele haga algo distinto, se cambia **aquí primero** y después en las dos apps.

## 1. Versiones y compatibilidad

- La Hija responde `"proto": N` dentro de `state`. Mochi TV tiene `PROTO` en `AppState.kt`; la Hija, `PROTO` en `Core.java`.
- Si la Hija tiene un `proto` menor que el de Mochi TV, Mochi TV muestra «Mochi Hija desactualizada» en Inicio.
- **Agregar** una orden, un argumento opcional, un campo de `state` o un aviso nuevo → sube `proto` en las dos apps.
  Mochi TV debe seguir funcionando (ocultando lo nuevo) si la Hija todavía no lo entiende: la Hija contesta
  `IllegalArgumentException` → error «acción desconocida» / «Ajuste desconocido».
- **Cambiar o quitar** algo existente rompe a la otra app: evitarlo; si no queda otra, mantener lo viejo
  una versión más y anotarlo en el historial.
- Cada cambio de protocolo sube también la versión de cada APK (`versionName`/`versionCode` de la Hija en
  `AndroidManifest.xml`; la de Mochi TV en `app/build.gradle.kts`).

### Historial
| proto | Mochi TV | Mochi Hija | Cambio |
|---|---|---|---|
| 0 | ≤ 2.0 | ≤ 1.5 | Sin número (todo lo de abajo) |
| 1 | 3.0 | 1.6 | `state` incluye `proto` |
| 2 | 3.5 | 1.9 | Despertador: `set` acepta `alarm_days` (lista 1‑7, 1 = domingo) y `alarm_volume` (‑1 = no tocar, 0‑100); `state.alarm` incluye `days` y `volume` |
| 4 | 4.0 | 2.3 | Vinculación con código (`/pair/*`, ver sección 5); orden `rotate_key` (solo Wi‑Fi); `set` acepta `telegram_enabled` y `eventsub_enabled`; Telegram encendido por defecto si hay token |
| 5 | 4.1 | 2.4 | `shot` devuelve un **JPEG** de hasta 1280 px de ancho (antes PNG de 1920 px): la Hija lo arma desde la captura cruda, sin comprimir a PNG. Compatible en los dos sentidos: Mamá decodifica JPEG o PNG |
| 6 | 4.3 | 2.5 | Vinculación: el anuncio mDNS suma el atributo `nombre` (nombre del aparato en Android TV) y `/pair/hola` responde `device`. Mochi TV además busca la tele recorriendo la red (POST `/pair/hola` a cada IP de su /24), así no hace falta escribir la IP |
| 7 | 4.4 | 2.6 | Registro de 48 h en archivos por día en las dos apps; `log` acepta `hours` y responde un archivo. La Hija mide la temperatura cada minuto (antes cada 2) |
| 8 | 4.5 | 2.7 | Una misma Hija en dos aparatos con **ajustes por aparato**: Kick (`kick_channels`, orden `open_kick`, `open_url` con `kick.com/<canal>`), **Modo pieza** (`pieza_mode`, `pieza_resume`, orden `pieza_free`, aviso `pieza`), **guardián de memoria** (`memory_guard`, `memory_guard_max`, `guard_keep`), `device_name`, `kick_package`; `state` suma `kick`, `pieza`, `guard`, `device`; los avisos llevan `from` (id del aparato) y las órdenes del buzón aceptan `to` opcional. Todo es agregado. **Mochi TV 4.5 maneja varias teles** (sección 7) |
| 11 | 4.10 | 2.17 | Órdenes nuevas `tv_off` (apaga la tele: duerme el aparato con `power_control_mode = to_tv` y restaura el ajuste), `cfg_export` (devuelve `{cfg, version, name}` con listas y ajustes, nunca claves) y `cfg_import {cfg}` (aplica cada ajuste con las validaciones de `set`; devuelve el estado más `message`, `restored`, `skipped`). `state.pieza` suma `tv` (`on`/`off`/vacío: lo que la tele dijo de sí misma por CEC). `open_failed` suma `why` (`kick_nav`: Kick se abrió sin entrar al canal). Con Tele compartida, el botón de encendido ya no prende la tele si se sabe que está prendida en otra entrada. Todo es agregado |
| 10 | 4.8 | 2.12 | Orden nueva `tv_on` (prender la tele en la entrada de este aparato; vale también con Tele compartida porque es explícita). Con Tele compartida, el **botón de encendido** (control físico o Google Home) prende la tele: la Hija lee el motivo del despertar/dormir en `dumpsys power` (`mLastGlobalWakeReason`/`SleepReason`) y, si fue el botón de encendido, hace `tv_on` y marca la tele en uso. `open_failed` suma `auto` y `tries`: el automático avisa **una sola vez**, al rendirse tras 3 intentos, y deja ese canal de lado (hasta que termine o 3 h). Kick prueba tres formas de abrir el enlace y recuerda la que funcionó en cada aparato. Todo es agregado |
| 9 | 4.7 | 2.11 | **Reparto entre teles**: aviso nuevo `watching` `{pf, ch, since, manual, name}` (qué directo muestra la tele; `ch` vacío = nada) y `pulse` suma `showing` (lo mismo); `set` acepta `share_streams` (por defecto `true`); `state` suma `peers {enabled, mine, others[{id,name,pf,ch,manual}]}`; el aviso `pieza` suma `live` y `closed`. «Modo pieza» pasa a llamarse **Tele compartida** en las pantallas (las claves `pieza_*` no cambian). La Hija no se reinstala con la misma versión de sí misma. Todo es agregado |
| 12 | 4.11 | 2.24 | **Twitch en el navegador de Mochi**: `set` acepta `twitch_web` (bool, por aparato, por defecto `false`): `open`, el automático y `open_url` de Twitch abren `https://www.twitch.tv/<canal>` en la actividad `TwitchWeb` de la Hija (proceso `:web`) en vez de la app de Twitch. Orden nueva `twitch_login` (abre `twitch.tv/login` en ese navegador; Twitch no deja completar el inicio de sesión ahí: la sesión se pasa por adb, ver LEEME de la Hija). `set` acepta además `twitch_web_mode` (`mobile` por defecto = m.twitch.tv, o `desktop`) y `twitch_web_chat` (bool, por defecto `false` = video a pantalla completa). `state` suma `twitch_web {enabled, logged, login, mode, chat, streaks[{ch,v,st,exp,at}], streaks_at, points{canal: saldo}}` (nunca la cookie). Aviso nuevo `twitch` `{k, ch, …}`: `k` = `racha` (`v`, `pts`), `racha_peligro` / `racha_aviso` (`text`, `url`), `cofre` (cofre disponible: lo reclama Nacho) o `premio` (`text`, `url`). Con el navegador en pantalla, `now.foreground` vale `com.mochi.twitch.tele.twitch`. Todo es agregado |
| 12 (cont.) | 4.11 | 2.24 | **Lista compartida entre teles** (pedido de Nacho): `set` acepta `lista_at` (ms) y cada cambio de `channels`/`kick_channels` la actualiza; `state` suma `lista_at`. Mochi TV, al cambiar la lista en una tele, la manda a las demás y **fija** en el canal del buzón `{"lista": "<{channels,kick_channels,at}>", "s": {id de cada tele: hmac(su mailbox_key, lista)}}`; cada Hija lo lee al arrancar y cada 10 min (y al instante si lo ve llegar), verifica SU firma y lo copia si es más nuevo. **Fin del directo sin el automático:** la Hija también se suscribe por EventSub al canal en pantalla; con `stream.offline` cierra Twitch, avisa `ended` y, si Tele compartida dice que la tele no está en uso, duerme el aparato sin mandarle «Standby» a la tele (`power_control_mode = none` durante la tecla). Respaldo cada 5 min solo si EventSub está caído |
| 13 (igual) | 5.0 | 3.0 | **Paquetes nuevos**: Mochi TV pasa a `com.mochi.twitch` (antes `com.casita.tele`) y Mochi Hija a `com.mochi.twitch.tele` (antes `com.casita.hija`). **El protocolo no cambia**: Mochi TV 5.0 sigue hablando con la Hija 2.26 (sirve para guardar la copia de ajustes antes de cambiarla), pero nunca le manda la Hija 3.0 encima, porque Android la instalaría como otra app y quedarían dos Hijas en la misma tele. El aviso `installed` lleva el paquete nuevo |
| 14 | 5.2 | 3.2 | **Llave sin Shizuku en teles con ADB de puerto fijo** (pedido de Nacho, para la TCL): la Hija revisa sola si la tele tiene ADB por red en puerto fijo (`adb tcpip`, normalmente 5555) conectándose a `127.0.0.1`. Si responde ADB normal, maneja la tele por ahí y no necesita Shizuku ni su código; si pide TLS (puerto dinámico, depuración inalámbrica de Android 11+) o está cerrado, sigue con Shizuku como siempre. Si Shizuku responde, se usa Shizuku. `state.shizuku` suma `mode` (`shizuku`, `adb` o vacío), `adb_port` y `adb_kind` (`fijo`, `dinamico`, `cerrado`, `sin_permiso`); el aviso `shizuku` suma `mode`. `set` acepta `adb_port` (int, opcional) para probar otro puerto. Todo es agregado: Mochi TV vieja lo ignora y Mochi TV 5.2 con una Hija vieja muestra «Shizuku» como antes |
| 14 | 5.2 | 3.3 | **Núcleo propio, sin Shizuku** (sin cambiar el número de protocolo: todo es agregado). La Hija lanza una vez por encendido su propio proceso con permisos de shell (con ADB fijo o Shizuku) y lo usa para todo. `state.shizuku.mode` puede valer `nucleo`; `state.shizuku.nucleo` (bool); `state.security` suma `nucleo` (ajuste), `nucleo_on` y `nucleo_via` (`adb`, `shizuku` o vacío). `set` acepta `nucleo` (bool, por defecto true) y `bot_orders` (bool, por defecto false: el bot de Telegram ya no acepta órdenes escritas, solo manda avisos). Mochi TV 5.2 lo muestra como llave sin entender el detalle |
| 15 | 5.5 | 3.5 | **Puente directo** (docs/PUENTE-DIRECTO.md). Órdenes nuevas solo de Mamá: `puente_pub` → `{pub}` (llave pública SPKI base64url de la tele, ECDSA P-256 en Keystore), `puente_boleto {boleto, firma}` (boleto base64url `{v:1,n,tele,nombre,pub,defecto,apps_ok,host,desde,hasta}` firmado P1363 por la llave de Mamá; la Hija rechaza `n` menor al último, otra `pub` o vencido) y `puente_off` (borra el boleto y corta). `set` acepta `claude` (bool, por defecto true): **veto** de Claude en esa tele para el camino directo y para órdenes con `_via=puente`. `state` y el aviso `pulse` suman `puente {on, conectada, hasta, n, claude, error}`: Mamá vuelve a firmar el boleto cuando quedan < 36 h. Todo es agregado |
| 16 | 5.6 | 3.6 | **Apps de la TCL por enlace** (revisión de Mochi Puente, 20/12/2026). `open_url` elige la app instalada que acepta el enlace: YouTube → SmartTube (`org.smarttube.stable`) y si no la oficial; `music.youtube.com` → Mochy Music (`com.mochy.mochymusic`) y si no YouTube Music; `t.me/<canal>/<n>` → TMPlayer (`com.tmplayer`, familia nueva). Si ninguna lo acepta responde error al tiro (antes «Abriendo…»); la respuesta suma `app`. `pluto.tv/live-tv/<nombre>` se rechaza (solo id). Orden nueva `pluto_find {q, limit?}` → `{results:[{id,name,number,category}]}` (también en `PUENTE_OK` y `PUENTE_DIRECTO_OK`; Mochi TV la contesta sola por el camino del celular con su lista de Pluto). Mochi TV tolera una Hija 3.5: solo `pluto_find` directo a la tele falla con «acción desconocida» |
| 17 | 5.7 | 3.7 | Orden nueva `tmplayer {accion, id}` (accion: lista, poner o seguir): `lista` → `{videos:[{id:"chat:mensaje:archivo", tipo: seguir o nuevo, titulo, chat, visto(ms)}]}` desde las tarjetas de TMPlayer en la pantalla de inicio; `poner {id}` reproduce una de esa lista (com.tmplayer.action.PLAY_FROM_HOME); `seguir` abre TMPlayer en «Seguir viendo». Está en `PUENTE_OK` y `PUENTE_DIRECTO_OK` (exige TMPlayer en `apps_ok`). Todo es agregado |
| 18 | 5.8 | 3.8 | `state.now.media` `{app, titulo, estado}` (MediaSession: lo que suena o está en pausa). Orden nueva `vol_pasos {pasos}` (−100 a 100, en `PUENTE_OK` y `PUENTE_DIRECTO_OK`). En la propia tele (`ro.hdmi.device_type=0`), `tv_volume` deja el número exacto con teclas en vez de HDMI-CEC. Todo es agregado |
| 19 | 5.9 | 3.9 | **Órdenes más rápidas.** `key` acepta `veces` (1‑30, en un solo `input keyevent`) y responde `veces`; `tv_volume` en la propia tele (TCL) aprieta solo la diferencia (comprobada con el volumen de Android) y contesta cuando quedó. Toda respuesta de orden suma `_ms` (tiempo en la tele); por el camino del celular Mamá suma `_ms_mama`. Todo es agregado: una Hija vieja ignora `veces` (Puente lo nota porque falta `veces` en la respuesta y sigue de a una) |
| 20 | 5.12 | 3.10 | Orden nueva `player {accion, buscar?, id?}` (Mochi Player 4.3+): `canales` (sin buscar = favoritos; buscar = letras/números/espacio y `.&+-`, ≤40) → `{canales:[{id, nombre, grupo, lista, favorito}]}`; `recientes` → `{recientes:[{id, titulo, tipo, quedaste_min?, dura_min?}]}`; `poner {id}` (id `[cr]` + 16 hex) y `seguir` (el primero de recientes) abren `PlayerActivity --es puente_id`. La Hija lee la puerta `content://com.mochi.player.puente` por shell (permiso DUMP). Nunca hay enlaces. En `PUENTE_OK` y `PUENTE_DIRECTO_OK`; exige Mochi Player en `apps_ok` y respeta la pantalla delicada. Todo es agregado |
| 21 | 5.13 | 3.11 | **Compartir videos de redes.** `open_url` ya no rechaza enlaces sin app propia: Facebook, TikTok, Instagram, X, Vimeo, Dailymotion, Streamable, listas `.m3u8`, archivos de video y otras webs se abren en **Mochi Player** (`am start … -d <url>`). Responde `app: com.mochi.player`. Error si falta Mochi Player, o si es de una red y Mochi Player es anterior a la 5.6. **Desde la IA** (`_via` puente o Puente directo) solo se aceptan apps propias y las redes de `Device.REDES`, siempre https; nunca un enlace cualquiera, y exige Mochi Player en `apps_ok`. Una Hija con proto < 21 contesta el error de antes: Mamá lo avisa. Todo es agregado |
| 22 | 5.13 | 3.12 | **Anime, estado y controles de Mochi Player en la tele** (Mochi Player 5.7+). La orden `player` suma `accion`: `buscar_anime {nombres}` → `{series}`; `ver_anime {nombres o serie, capitulo?, audio?}` abre el capítulo y responde `{titulo, sin_doblaje, message}`, o `{elegir:[…]}` sin abrir nada si hay varias temporadas; `anime_nuevo` → `{capitulos}`; `estado`; `control {que, segundos?, minutos?, velocidad?}`. La Hija revisa cada argumento y lo pasa en b64 a `content://com.mochi.player.puente` (permiso DUMP). Mismos permisos que antes: `apps_ok` y pantalla delicada. Mamá no cambia: ya deja pasar `player`. Todo es agregado |
| 23 | 5.14 | 3.13.0 | **Limpieza.** `log {hours}` acepta hasta 168 (una semana; la Hija guarda como mucho 16 MB y borra lo más viejo). `nucleo` y `bot_orders` ya no se eligen: la Hija los acepta en `set` y los ignora (núcleo siempre activado, órdenes escritas en el bot siempre apagadas). `twitch_session {clear}` borra en el momento la sesión, las rachas y los puntos, aunque el navegador esté cerrado, y responde error si no pudo. `state.twitch_web` agrega `pending` (bool): hay una sesión recibida que se usará al abrir el navegador. Mochi TV 5.14 sigue entendiendo Hijas desde el proto 19 |
| 24 | 5.15 | 3.14.0 | **Casa (Cloudflare) y vinculación con el mismo número.** Camino nuevo fuera de casa (sección 2.2), al lado de Telegram mientras exista. Orden nueva `casa {host}` (solo Wi‑Fi) y `state.casa {host, conectada, error}`. Orden nueva `apk` (solo Casa): la APK en trozos cifrados, hasta 60 MB. El aviso `live` puede traer `foto` (JPEG de 640 px en base64, al lado de `ev`; solo por Casa). La vinculación cambia entera (sección 5): ya no hay código que escribir ni J‑PAKE; una Hija anterior a la 3.14 no se puede vincular con Mochi TV 5.15 (se actualiza primero). Las ya vinculadas pasan solas a Casa y siguen funcionando igual por Wi‑Fi desde el proto 19 |
| 25 | 5.16 | 3.15.0 | **Sin Telegram.** Se fueron los bots, el canal privado y `card`; `telegram_enabled` y `chat_notify` se aceptan en `set` y se ignoran. Las dos apps borran de su almacenamiento el token, el canal y el chat. Fuera de casa todo va por Casa y siempre en sobre. Casa: la tele pone `i` a cada aviso y lo guarda hasta que el conector contesta `ok {i}` (conector 1.15.1). Mochi TV usa el **mismo id** si repite por Casa una orden que ya intentó por Wi‑Fi, para que la tele no la haga dos veces |
| 3 | 3.7 | 2.1 | Nueva orden `tv_volume` `{level}`: activa CEC, baja la TV a 0 y la sube a `level`, y apaga CEC si estaba apagado |

## 2. Transporte

Dos caminos (Wi‑Fi y Casa) con **la misma clave secreta compartida** (`mailbox_key`, HMAC-SHA256). Nadie sin la clave puede dar órdenes.

### 2.1 Wi‑Fi de casa (rápido)
- La hija escucha en `http://<IP del Chromecast>:8767`. Solo acepta IPs privadas.
- Orden: `POST /api/<orden>` con cuerpo JSON y encabezados:
  - `X-Tele-Id`: id al azar (6-40 letras/números), no se puede repetir.
  - `X-Tele-Ts`: hora Unix en segundos (vale ±120 s).
  - `X-Tele-Sig`: `hmac_sha256(clave, id + "\n" + ts + "\n" + orden + "\n" + cuerpo)` en hexadecimal.
- `GET /health` → `{"ok":true}` (sin firma).

### 2.2 Fuera de casa: Casa (Cloudflare, proto 24)
- Los dos aparatos abren un WebSocket a `wss://<conector>/casa/v1` del conector de Mochi Puente (`mochi-puente/worker/src/casa.js`).
  No tiene relación con lo que usa la IA: otra ruta, otro Durable Object, otra etiqueta de firma. Apagar a Claude no lo corta.
- **Entrada:** `POST /casa/v1/nonce` → `{nonce}`; después el WebSocket con `X-Mochi-Rol` (`mama`/`tele`), `X-Mochi-Id` (`mama` o
  `device.id`), `X-Mochi-Nonce`, `X-Mochi-Firma` = ECDSA P‑256 de `nonce|rol|id|host|mochi-casa-v1` y, la tele, `X-Mochi-Pub`.
  Mochi TV firma con la llave de su Keystore (`MAMA_PUB` en el conector); la tele con la suya, y entra solo si Mochi TV la registró.
- **Mochi TV →** `teles {teles:[{id,pub}]}` (lista completa: la que no viene se corta) · `orden {to,id,m,b?}` · `lista {to,m}` ·
  `ok {n}` (aviso recibido). **→ Mochi TV:** `estado {teles:[{id,on}]}` · `no {id}` (la tele no está conectada) · `res {de,id,m,b?}` ·
  `aviso {n,de,m}`. **La tele →** `res {id,m,b?}` · `aviso {m,i,p?,u?}` (`i`: id para el acuse; `p`: qué directo muestra; `u`: solo importa el último).
  **→ la tele:** `ok {i}` (aviso guardado) · `orden` · `lista` · `muestra {de,p}`.
- `m` es siempre un sobre cifrado (`{"o","s","to"}`, `{"re","ok","x"}`, `{"v","s","from","ev"}`); `b`, un archivo
  cifrado en base64 (dato asociado `archivo|<id>` o `trozo|<id>`). Cloudflare no tiene la clave: solo ve qué aparato habla y `p`.
- La lista compartida va como `lista`, sellada para cada tele con el dato asociado `lista|<device.id>`; adentro, el mismo texto firmado.
- Las órdenes **no se guardan**. Los avisos, hasta 24 h (200 como máximo). Topes: 1 MiB por mensaje, 256 KB por aviso, 10 teles.
- **`apk {tr, i, size, sha256}`** con el trozo en `b` (512 KB; máximo 600): en orden desde `i = 0`, que trae tamaño y SHA‑256. La tele
  contesta `{sigue}` y, con el último, compara el SHA‑256 e instala.
- **Alta de una tele:** cuando Mochi TV la ve por Wi‑Fi (respuesta cifrada) y todavía no usa este conector, pide `puente_pub`, la registra
  y le manda `casa {host}`. Por eso cambiar de conector o dar de alta una tele exige estar en casa.
- **Ping:** texto `ping` a los 40 s sin oír nada (Cloudflare contesta `pong` solo); sin respuesta en 20 s, se reconecta. No subirlo: el
  router de la casa bota sin avisar las conexiones calladas entre 70 y 85 s.
- `twitch_session`, `rotate_key` y `casa` no viajan por aquí: solo Wi‑Fi.
- **Orden de los caminos en Mochi TV:** Wi‑Fi (4 s) → Casa. La orden repetida por Casa lleva el **mismo id** que por Wi‑Fi: si la tele ya
  la recibió y solo se perdió la respuesta, no la hace de nuevo y contesta que ya le había llegado. Las que solo preguntan llevan uno nuevo.
- **Acuse de los avisos (proto 25):** la tele guarda cada aviso (30 como máximo) hasta el `ok {i}` del conector y al reconectar lo manda de
  nuevo; Mochi TV descarta los repetidos por el `id` de adentro. Del pulso y de `watching` solo vale el último.

- **Despertar a Mochi TV (Mochi TV 5.17, conector 1.16.0; no cambia el proto ni la Hija):** Mochi TV ya no vive conectada. Manda
  `push {tok, p?}` (su token de Firebase); cuando llega un aviso y ella no está, el conector le pide a Google que la despierte con
  `{t:"casa"}`, sin decir qué tele ni qué pasó. Ella se conecta, recibe los avisos guardados y después **`fin`** (ya llegó todo).
  El pulso (`u`) y `watching` (`p`) no despiertan. Si una tele se calla 26 min, o vuelve, también despierta.
  - **Prueba:** con `p`, el conector devuelve ese mismo texto por Google. La conexión fija se apaga recién cuando una prueba vuelve;
    se repite cada 3 h (cuando recoge por su cuenta) y, si dos seguidas no vuelven en 10 min, regresa la conexión fija; si Android no
    la deja partir con la app cerrada, una notificación pide abrirla.
  - **Acuse:** `ok {n}` sale después de mostrar el aviso; si la app se cierra antes, el conector lo repite y se descarta por `id`.
  - Sin el secreto `FIREBASE_SERVICE_ACCOUNT`, o en una compilación sin Firebase, todo sigue con la conexión fija.

## 4. Avisos (Hija → Mamá)
La hija **no dibuja notificaciones**: manda por Casa datos cortos cifrados y firmados, `{"v": sobre, "s": hmac, "from", "ev"}`, y la mamá los convierte en notificaciones con tarjeta.

| `ev` | datos | qué muestra la mamá |
|---|---|---|
| `live` | `ch, name, game, viewers` | 🔴 tarjeta con la miniatura del directo, la foto del canal, «Apagar automático» |
| `ended` | `ch, next` | 📴 terminó (y cuál sigue) |
| `open_failed` | `ch`; proto 10: `auto`, `tries` | ⚠️ no se pudo abrir (con `auto`: el automático se rindió tras 3 intentos y sigue con el resto de la lista) |
| `reboot` | `cut, back` (Unix), `before, now` (°C), `reason`, `shizuku` | ⚡ tarjeta durazno con horarios y temperaturas |
| `alarm` | `time, result` | ⏰ tarjeta de amanecer, «Apagar despertador» |
| `shizuku` | `ok`, proto 25: `normal` (la tele quedó como de fábrica mientras no obedece), `mode` (proto 14: `shizuku` o `adb`) | 🔑 se cayó o volvió la llave (Shizuku o ADB de puerto fijo) |
| `installed` | `ok, name, version, previous, result` | 📦 la hija se actualizó a sí misma (o ❌ si no) |
| `pulse` | `live[{ch,name,viewers,game}], watching, temp, ram_used_mb, ram_total_mb, auto` | actualiza la **notificación fija** (sin sonido), cada 10 min o cuando cambia quién está en vivo |
| `twitch` | `k` (`racha`, `racha_peligro`, `racha_aviso`, `cofre`, `premio`), `ch`, y según `k`: `v`, `pts`, `text`, `url` | (proto 12) Lo que Twitch le avisó al navegador de Mochi (la Hija solo escucha, nunca reclama nada): 🔥 racha ganada, ⚠️ racha en peligro (al tocar, abre el canal en el teléfono para mirar un clip o un video), 🎁 cofre disponible, 🏅 premio de Drops |
| `pieza` | `busy` (bool), `why`, `wait`; proto 9: `live` (había un directo), `closed` (apps cerradas) | 📺 (proto 8) Tele compartida: alguien usa la tele (`busy: true`) o quedó libre |
| `watching` | `pf` (`twitch`/`kick`), `ch` (vacío = nada), `since` (Unix), `manual`, `name` | (proto 9) Nada: es para las **otras Hijas** (reparto entre teles). Mamá lo ignora |

Desde proto 8, `live`, `ended` y `open_failed` llevan `pf: "kick"` cuando son de Kick (sin `pf` = Twitch), y todo aviso lleva
`from` = `device.id` del aparato que lo manda (en el JSON interno, junto a `ev`, `d`, `ts`, `id`).

Los avisos se borran del canal a las 6 h (el pulso, a los 15 min). La mamá descarta los repetidos y los de más de 24 h.

### 2.3 Touchpad (solo Wi‑Fi)
- La mamá abre un socket TCP a `<IP>:8769`. Primera línea: `hola <id> <ts> <hmac(clave, "touch\n"+id+"\n"+ts)>`, y la tele responde `ok`.
- Después, líneas: `m dx dy` (mover), `w n` (rueda), `b botón 1|0` (apretar/soltar), `c botón` (clic), `k tecla` (`back`, `home`, `up`, `down`, `left`, `right`, `select`, `volume_up`, `volume_down`, `play_pause`, `mute`, `backspace`), `t texto` (sin tildes), `p` (mantener viva la conexión).
- La hija crea un mouse y un teclado virtuales («Mochi Touchpad») con la herramienta `hid -` de Android, a través de Shizuku.

---

## 3. Órdenes (Mamá → Hija)

| Orden | Argumentos | Qué hace |
|---|---|---|
| `state` | — | (proto 8 suma `kick {channels[], watching, keys, package, installed, error}`, `pieza {enabled, busy, why, since, resume, waiting, text}`, `guard {enabled, max, keep, text}`, `device {id, name, model}`) Estado completo: canal actual, si se reproduce, lista con en vivo/espectadores/fotos, automático, despertador (`time`, `url`, `content`), `settings`, `sys` (RAM y disco), `chan_times` (inicio, fin y duración de cada canal), temperatura de la última hora, Shizuku, versión, `lan` |
| `shot` | — | Captura de la pantalla en JPEG, hasta 1280 px de ancho (Hija < 2.4: PNG) |
| `open` | `channel` | Abre el canal en Twitch y comprueba que suene (el automático espera `manual_hold_minutes`, 60 por defecto) |
| `key` | `key` | Tecla del control (ver lista del touchpad) |
| `toggle` | `what`: `auto` / `alarm` / `captures` | Invierte el valor (obsoleta: Mamá manda `set` con el valor que se ve) |
| `resume_auto` | — | Saca la espera por uso manual del automático |
| `set` | (proto 9 suma `share_streams`) cualquiera de: `channels` (lista ≤10), `pluto_alarm_time`, `alarm_url`, `pluto_alarm_enabled`, `alarm_days`, `alarm_volume`, `auto_enabled`, `screenshot_enabled`, `schedule_enabled`, `schedule_start`, `schedule_end`, `switch_mode` (`priority`/`wait`), `manual_hold_minutes`, `chat_notify`. **Proto 8:** `kick_channels` (lista ≤10, también acepta enlaces kick.com), `pieza_mode`, `pieza_resume` (`auto`/`wait`), `memory_guard`, `memory_guard_max` (1‑10), `guard_keep` (paquetes que nunca se cierran), `kick_package` (por defecto `com.kick.mobile`), `device_name` | Cambia ajustes; devuelve el estado. En Modo pieza `pluto_alarm_enabled: true` da error (el despertador prende la tele) |
| `open_kick` | `channel` | (proto 8) Abre el canal en la app de Kick (`https://kick.com/<canal>` con `-p <kick_package>`) y comprueba que suene; misma espera por uso manual que `open` |
| `tv_on` | — | (proto 10) Despierta el aparato y prende la tele en su entrada (One Touch Play). En el Chromecast activa HDMI‑CEC si hacía falta y lo apaga a los 2 min. Con Tele compartida marca la tele en uso |
| `twitch_session` | `iv`, `ct` (cifrado) | (proto 12) **Solo Wi‑Fi** (por Casa se rechaza). Sesión de Twitch para el navegador de la tele, cifrada con AES‑GCM: clave = SHA‑256("mochi-twitch-sesion-v1\|" + `mailbox_key`), dato asociado "twsesion\|" + `X-Tele-Id`. Adentro `{cookies}` (exportación de Cookie-Editor, solo twitch.tv) o `{clear: true}`. La Hija la guarda cifrada y el navegador la importa |
| `twitch_login` | — | (proto 12) Abre el inicio de sesión de Twitch en el navegador de Mochi (`TwitchWeb`); cuenta como uso manual. Se completa con el touchpad |
| `tv_off` | — | (proto 11) Apaga la tele por HDMI‑CEC durmiendo el aparato. Sin Tele compartida cuenta como uso manual (el automático espera) |
| `cfg_export` | — | (proto 11) Copia de listas y ajustes de este aparato, sin claves |
| `cfg_import` | `cfg` | (proto 11) Restaura una copia; lo inválido se saltea y se cuenta |
| `pieza_free` | — | (proto 8) Marca la tele de la pieza como apagada (por si la detección se equivocó) |
| `cec_info` | — | (proto 8) Lo que ve el aparato por HDMI‑CEC (solo lectura, para diagnosticar el Modo pieza) |
| `tv_volume` | `level` (0‑100) | Deja el volumen de la TV en ese nivel por HDMI‑CEC (activar `volume_control_enabled`, esperar 2 s, teclas de a 5 con pausa) |
| `alarm_test` | — | Prueba el despertador ya |
| `open_url` | `url` | Abre un enlace de YouTube, YouTube Music, Pluto TV, Twitch o (proto 16) un post de Telegram en la tele. **Proto 16:** la app la elige la Hija entre las instaladas que aceptan el enlace (SmartTube › YouTube; Mochy Music › YouTube Music; TMPlayer para `t.me`); si ninguna, error inmediato. **Proto 21:** lo que no tiene app propia va a Mochi Player. Responde `{message, app}` (lo usan «Compartir» y «Probar canal»). **Pluto TV:** el enlace debe llevar el id del canal: `https://pluto.tv/live-tv/<id de 24 caracteres>`, **sin** `/en/` ni nombre (probado en el Chromecast; con nombre o con idioma Pluto se queda en su inicio). Los ids salen de `https://api.pluto.tv/v2/channels.json` (campo `_id`); Mamá convierte los enlaces con nombre. La Hija abre primero la app, espera que cargue y recién ahí manda el canal (en frío Pluto lo ignora) |
| `search` | `q` | Busca en Twitch (la mamá normalmente busca sola) |
| `pluto_find` | `q`, `limit?` (1‑10, 8) | Proto 16. Busca canales de Pluto TV por nombre en la lista del país de la tele → `{results:[{id,name,number,category}]}`. Con el id se arma `https://pluto.tv/live-tv/<id>` para `open_url` |
| `apps` | `kind` (`music` opcional) | Apps instaladas con `version`, `size_mb` y `ram_mb` (si está abierta); `free_mb` del disco |
| `app_info` | `package` | Ficha: versión, peso (app/datos/caché), RAM ahora y máxima (`VmHWM`), último uso, minutos de uso hoy y en 7 días, fechas, `can_uninstall`, `protected` |
| `app_do` | `package`, `what` (`open`/`stop`/`uninstall`), `confirm` | Abre, detiene o desinstala (desinstalar exige `confirm: true`). Mochi Hija y Shizuku están protegidas; las de sistema no se desinstalan |
| `free_cache` | — | Libera la caché de **todas** las apps (`pm trim-caches`). En este Chromecast `pm clear --cache-only` se cuelga y no borra nada |
| `install` | Wi‑Fi: `POST /api/install`, cuerpo = la APK, misma firma (`hmac(clave, id\nts\ninstall\n + APK)`). Por Casa: orden `apk` en trozos, hasta 60 MB (sección 2.2) | Instala con `pm install -r` por Shizuku. Rechaza versiones más viejas, Shizuku, paquetes divididos y si no quedan 400 MB libres. Si es la propia hija responde primero y avisa `installed` al volver |
| `open_app` | `package` | Abre una app |
| `player` | `accion` (`canales`/`recientes`/`poner`/`seguir`; proto 22: `buscar_anime`/`ver_anime`/`anime_nuevo`/`estado`/`control`), `buscar?`, `id?` | (proto 20) Mochi Player por comandos: canales por nombre o favoritos, «Seguir viendo» y poner por id opaco (ver historial) |
| `shizuku` | — | Estado de la llave |
| `log` | — · o `hours` (1‑168; hasta el proto 22, 1‑48) | Sin argumentos: últimas 60 líneas (JSON `log`). Con `hours`: el registro completo de esas horas como **archivo** gzip (Wi‑Fi: cuerpo `application/gzip`; Casa: en `b`, igual que la captura) |

---

## 5. Vinculación (protocolo 24)

El mismo número en la tele y en el celular, y «Sí» en los dos. **Solo por el Wi‑Fi de casa**, nunca por Casa ni por la IA.
Hasta el proto 23 era un código de 6 cifras que se escribía en el celular (J‑PAKE); ya no existe.

**Cuándo escucha la tele:** solo con la pantalla de Mochi Hija abierta en «Vincular un celular» (se abre sola si no tiene claves) y por
2 minutos. Al salir de la pantalla se cierra. Se anuncia por mDNS como `_mochihija._tcp` (`modo`, `v` = 2, `nombre`). Mochi TV la
encuentra por mDNS o recorriendo la /24 del Wi‑Fi. Solo se aceptan IPs privadas, y 5 intentos por ventana.

**Pasos** (`POST http://<tele>:8767/pair/<paso>`, JSON, sin firma HMAC):
| Paso | Envía Mochi TV | Responde la tele |
|---|---|---|
| `hola` | `{}` | `{mode: recibir/entregar, v: 2, device}` |
| `uno` | `{sid, c, nombre}` | `{pub, n, info}` (`info`: JSON en texto con `device`, `id`, `mode`, `version`) |
| `dos` | `{sid, n, pub}` | `{ok}` · desde aquí la tele muestra el número |
| `fin` | `{sid, m}`, después del «Sí» en el celular | `{espera: true}` hasta el «Sí» de la tele; después `{m}` |

- `c` = SHA‑256(nonce ‖ clave pública) del celular: se compromete **antes** de ver los datos de la tele, así alguien en medio no puede
  buscar claves que den el mismo número. La tele lo comprueba en `dos`.
- Claves P‑256 nuevas cada vez. PRK = HMAC(SHA‑256(todo lo dicho, con sus largos), ECDH). De ahí salen el número (6 cifras) y dos claves
  AES‑256‑GCM: una de ida y otra de vuelta. Si alguien cambió un byte de lo que se dijo en claro, los números no coinciden.
- Con «No» en cualquiera de los dos lados no se manda ninguna clave.
- `fin` con la tele sin claves (`recibir`): Mochi TV manda `{claves: {...}}`, con una `mailbox_key` propia de esa tele. Con claves
  (`entregar`): manda `{pedir: true}` y la tele contesta sus `claves`. La respuesta trae siempre `{ok, address, proto}` y se puede pedir de
  nuevo por 60 s, por si se perdió en el camino.
- El código está en `Vinculo.java`, igual en las dos apps; `pruebas/vinculo/correr.sh` lo prueba (también con alguien en medio).
- Claves que viajan: `mailbox_key`, `twitch_client_id`,
  `twitch_client_secret`, `eventsub_refresh_token`. La tele las guarda en su Keystore (Vault) y queda funcionando sin
  reiniciar; Mochi TV guarda la dirección de la tele y una copia de las claves de la tele para configurar teles nuevas.

### `rotate_key` (solo Wi‑Fi)
Firmada con la clave actual como cualquier orden. Cuerpo `{iv, ct}`: AES‑256‑GCM con clave
`SHA‑256("mochi-rotar-v1|" + clave actual)` y dato asociado `rotar|<X-Tele-Id>`; adentro `{new_key}` (64 hex).
No viaja por Casa.


---

## 6. Ajustes por aparato (proto 8)

Una sola APK (`com.mochi.twitch.tele`) para todos los aparatos. Lo que cambia entre el Chromecast y la TV-Box son **ajustes**
guardados en cada aparato (todos apagados por defecto, así el Chromecast sigue igual):

| Ajuste | Chromecast | TV-Box pieza | Qué hace |
|---|---|---|---|
| `share_streams` | sí | sí | (proto 9) Reparto entre teles: el automático salta los directos que ya muestra otra tele (ver sección 8) |
| `pieza_mode` | no | **sí** | **Tele compartida** (antes «Modo pieza»). Nunca toca HDMI‑CEC ni prende la tele; escucha CEC y, si prenden la tele en esta entrada, sale de Twitch/Kick, cierra las apps y frena el automático. Sin despertador ni `tv_volume` |
| `pieza_resume` | — | `auto` o `wait` | Al apagar la tele: vuelve solo al automático al minuto (`auto`) o espera `resume_auto` (`wait`) |
| `memory_guard` / `memory_guard_max` | no | **sí** / 3 | Como mucho N apps en segundo plano; cierra las usadas hace más tiempo |
| `twitch_web` | no | **sí** | (proto 12) Ver Twitch en el navegador de Mochi en vez de la app de Twitch para TV (la app de TV no cuenta racha ni puntos: probado 08/12/2026; el navegador cuenta racha, puntos y Drops) |
| `twitch_web_mode` / `twitch_web_chat` | — | `mobile` / `false` | (proto 12) Celular (m.twitch.tv) o escritorio; chat al costado o video a pantalla completa |
| `kick_channels` | (opcional) | (opcional) | Lista de Kick; el automático la usa cuando no hay nadie de la lista de Twitch en vivo |
| `device_name` | «Chromecast» | «TV-Box pieza» | Nombre en avisos y tarjetas |

Se cambian con `set` (Mochi TV), y se pueden dejar listos al
instalar con `SetupReceiver` (`--ez pieza_mode true --ez memory_guard true --es device_name "TV-Box pieza"`).

**Detección de la tele (Modo pieza), solo escuchando:** historial de mensajes CEC de `dumpsys hdmi_control`
(`Set Stream Path`/`Routing Change`/`Routing Information` a nuestra dirección física, `User Control Pressed` a nuestra
dirección lógica, `Request Active Source` con nosotros como fuente → **prendida**; `Standby` o `Report Power Status`
en espera desde la tele, `Active Source` de otro aparato, otra entrada → **apagada**), más «somos la fuente activa» y
el estado de energía del aparato (se durmió → apagada; se despertó sin que la Hija lo despertara → prendida).
Nunca manda `Image View On`/`One Touch Play`; si encuentra `hdmi_control_one_touch_play_enabled = 1`, lo vuelve a 0.

---

## 7. Varias teles en Mochi TV (Mochi TV 4.5, proto 8)

- Mochi TV guarda una lista de teles («lugares»). Cada una tiene **su propia** `mailbox_key`, dirección Wi‑Fi y
  copia de claves. La primera usa las claves de siempre (`key`, `lan`, `tele_bundle`); las demás, `clave@<n>`.
  Twitch del celular es uno solo para todas.
- Arriba de la app se elige qué tele manejar; Inicio, Canales, Control y Ajustes muestran esa. Cada pedido queda fijo a la
  tele con la que empezó aunque cambies de tele en la pantalla.
- **Añadir otra tele** (Ajustes → Dispositivos, o el aviso de Inicio): la vinculación de la sección 5. Mochi TV le manda una
  `mailbox_key` **nueva** y copia
  de la tele principal Twitch y Kick. Así ninguna orden de una tele sirve para la otra.
- **Avisos:** Mochi TV prueba la firma con la clave de cada tele; la que coincide dice de qué tele es el aviso (se nombra en
  la notificación y el botón «Apagar automático» va a esa tele).
- Con `state.device.id` de la Hija 2.7, Mochi TV recuerda el id y (si no le pusiste nombre) el nombre de cada tele.
- La copia cifrada incluye todas las teles.

---

## 8. Reparto entre teles (proto 9, Hija 2.11)

Objetivo: que el automático de dos teles con listas parecidas nunca abra el mismo directo (a mano sí se puede repetir). Si el Chromecast está con el n.º 1 de la
lista, la TV-Box abre el siguiente en vivo (Twitch y después Kick). Funciona sin Mamá.

- **Anuncio:** cada Hija manda `watching` por Casa cuando empieza a mostrar un directo (al pedirlo, no al
  confirmarlo, para que la otra se entere antes), cuando lo deja (`ch` vacío) y, como renovación, dentro de cada `pulse`
  (`showing`, cada 10 min). Un anuncio vale **25 min** si no se renueva.
- **Lectura:** el conector le pasa a cada tele solo `muestra {de, p}` de las otras, ya limpio, y la Hija lo revisa otra vez.
  Solo se aceptan `pf` (`twitch`/`kick`), `ch` (`[a-z0-9_-]{2,40}`), `since` y `manual`, y lo único que pueden provocar es que el automático
  **salte** un canal. Nunca abren, cierran ni cambian nada.
- **Si sales del directo con el control**, a los 2 minutos se deja de anunciar. Si vuelves a él a mano no se anuncia de nuevo:
  la Hija no sabe en qué canal estás, y anunciar uno que no muestras sacaría a la otra tele de ese directo.
  Mientras tanto otra tele puede abrirlo, y esta no «cede» (no abre otro directo encima de lo que estés viendo).
- **Conflicto** (las dos quieren el mismo canal): se lo queda la que lo abrió **a mano**; si las dos son automáticas, la que
  lo abrió **antes** (`since`); si empatan, la de `device.id` menor. La otra pasa al siguiente en vivo libre de su lista;
  si no queda ninguno, vuelve al inicio. Lo abierto a mano nunca cede.
- **Ajuste:** `share_streams` (por defecto `true`), en Mochi TV (Ajustes → Esta tele).
