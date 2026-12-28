# Mochi Puente

**Para qué existe:** para que Nacho le hable a Claude («ponme algo de Ado», «¿qué suena?», «ponme el video
de Hola Soy Germán») y Claude maneje las apps del celular, sin ADB ni depuración.

- Paquete `com.mochi.puente` · Celular · Android 12 o más nuevo.
- Versión **1.13** (conector 1.15.1). El `versionCode` es el número de compilación.

> **Conector 1.15.1 (24/12/2026):** le confirma a cada tele que guardó su aviso, para que lo repita si se perdió (protocolo 25).
>
> **Conector 1.15.0 (24/12/2026): Casa.** Mochi TV y sus Mochi Hija hablan por aquí cuando no están en el mismo Wi‑Fi (`src/casa.js`, ruta
> `/casa/v1`, protocolo 24 de Mochi Twitch). Reemplaza a los bots de Telegram. Es aparte de lo que usa la IA: otro Durable Object, otra
> firma, y ninguna herramienta nueva. Todo pasa cifrado con claves que Cloudflare no tiene.

> **En la rama `claude/mochi-tube-ia` (28/12/2026): Mochi Tube 3.0 se maneja por IA.** `tube_estado` (qué suena y dónde),
> `tube_control` (pausa, seguir, siguiente, adelantar, ir), `tube_cola` y `tube_a_la_tele` (enviar, traer, soltar; usa la conexión
> propia de Mochi Tube, sin Mochi TV). Parte apagado: se activa en Mochi Tube › Configuración › Dispositivos. Nunca toca la cuenta de
> YouTube, ni conecta aparatos, instala o cambia ajustes. Falta probarlo en el celular.

> **Conector 1.14.0 (24/12/2026): Mochi Player ya no existe, es Mochi Play.** Las IA ven ese nombre en todo (las herramientas siguen
> llamándose `player_*` para no romper conexiones). Si Mochi Play está cerrada en la tele, el conector la abre y repite la orden solo
> (la TCL no la deja partir sola: `OP_AUTO_START`); si solo es una pregunta, no la abre para no tapar lo que se está viendo.

> **1.13 (24/12/2026): se actualiza sola y estrena Mochi Diseño.**
> - **Actualizar**: la tarjeta avisa si hay una versión nueva, la baja y la instala con un botón. Mira sola al abrir la app (cada
>   6 horas como mucho). Android pide permiso la primera vez y pregunta antes de cada instalación.
> - Lee `estable.json` (y `prueba.json` si activas «Versiones de prueba») del release `versiones-mochi-puente`, que escribe
>   `mochi-puente.yml`. **No borrar ese release.** Antes de instalar comprueba tamaño, sha256, paquete, firma y que sea más nueva.
> - **Ninguna IA puede actualizar ni instalar**: no hay herramienta del conector ni orden de ADB que llegue a `Actualizador.java`.
> - **Diseño**: colores, letra Quicksand, esquinas y piezas de Mochi Diseño (`Diseno.java`). Un solo botón blanco por pantalla,
>   íconos en vez de símbolos y hoja propia para confirmar. `build.sh` falla si la pantalla inventa un color o un tamaño.

> **1.12 / conector 1.13.0 (24/12/2026): tu biblioteca de Mochi Play 6.0.** Herramientas nuevas, solo en el celular: `player_viendo`,
> `player_proximos` y `player_marcar` (solo sube, nunca baja). `player_ver_anime` acepta `temporada` y `en_que_voy`. Necesita Mochi Play
> 6.0 y esta versión de Mochi Puente en el celular. Se apaga en Mochi Play › Ajustes › IA.

> **Conector 1.12.0 (22/12/2026): anime y controles de Mochi Player en la tele.** `player_ver_anime_tele` (nombres o serie, capítulo, audio,
> `solo_buscar`), `player_control_tele` y `player_estado_tele`, con `tele` opcional. Mismos argumentos y revisiones que en el celular. Necesita
> Mochi Hija 3.12 y Mochi Player 5.7 en esa tele, y Mochi Player permitida en Mochi TV.

> **1.11 / conector 1.11.0 (22/12/2026): las búsquedas de YouTube y YouTube Music salen desde el celular.** YouTube empezó a
> responder 403 a Cloudflare. Ahora el conector le pide la búsqueda al celular (op `youtube`, `BusquedaYt.java`) y, si no
> puede, intenta directo. Las herramientas MCP son las mismas. Puerta cerrada: solo youtube.com y music.youtube.com, solo
> buscar, página de artista y radio, sin cuenta; cada dato se revisa en el celular. Sin celular conectado no hay búsquedas.
> - **1.11.1 (parlante mudo):** a veces YouTube da una dirección de audio que entrega el primer mega y al resto responde 403. La
>   app ahora revisa el final de cada canción antes de mandarla, pide otra si no sirve y no guarda las malas.
>   Si YouTube bloquea la conexión por exceso de pedidos («not a bot»), deja de pedir por 10 min y lo dice. Y solo dice
>   «Sonando» cuando el parlante lo confirma (antes decía que sí aunque la hubiera descartado).

> **1.10 / conector 1.10.1 (22/12/2026): módulo Mochi Player en el celular** (anime, canales IPTV, seguir viendo, controles y
> cartelera). Va por la op genérica `app` (tabla fija en `App.java`). Cuando hay algo que abrir, Mochi Player devuelve un id
> suyo (`abrir`) y Mochi Puente abre siempre la misma pantalla con ese id: nunca viaja un enlace. Herramientas en
> `mochi-player/LEEME.md`. Se apaga en Mochi Play › Ajustes › IA (Mochi Player › Ajustes hasta la 5.7).
> - **1.10.1:** si el servicio quedó muerto tras actualizar, abrir Mochi Puente lo vuelve a encender (antes había que apagarlo y prenderlo).

> **1.6 / conector 1.7.0 (21/12/2026): acceso seguro para varias IA (Claude, ChatGPT, Gemini…).**
> - **Dirección corta y sin clave:** `https://<worker>/mcp`. Cada IA entra con **OAuth 2.1** (PKCE + registro
>   dinámico): al agregar el conector, la IA abre una página que muestra un **código de 6 dígitos** y espera. Mochi
>   Puente avisa en el celular («ChatGPT quiere conectarse · código 482 913») y Nacho **aprueba o rechaza**. Sin esa
>   aprobación no hay token: tener la dirección ya no sirve de nada.
> - **Un interruptor por IA** en la app (tarjeta «Inteligencias artificiales»), y debajo otro de **Teles**. Se
>   revisan en Cloudflare en cada llamada: apagar una IA le corta todo al tiro (aunque tenga sesión vigente), y apagar
>   sus Teles le corta las teles **por los dos caminos** (directo Cloudflare → tele y por el celular → Mochi TV).
>   «Quitar sus conexiones» borra sus sesiones (tendrá que conectarse y aprobarse de nuevo).
> - La IA se reconoce por la dirección a la que vuelve (claude.ai, chatgpt.com, gemini.google.com), no por el
>   nombre que dice ser. Las apps de computador (vuelven a localhost) muestran el nombre con ese aviso.
> - **El enlace antiguo con clave (`/mcp/<MCP_KEY>`) se eliminó** en el conector 1.7.2: cualquier `/mcp/<algo>`
>   responde 404 y el secreto `MCP_KEY` se borró del Worker. Solo se entra por `/mcp` con OAuth.
> - En el conector solo se guarda el hash de cada token; acceso 1 h, renovación 60 días (cambia en cada uso).

> **1.5 (21/12/2026): la música suena sin abrir Mochy Music en pantalla** (pedido de Nacho: reproducir tardó ~11 s
> porque se abría la app). Si el control remoto de Mochy no contesta, Mochi Puente se conecta a su servicio de música
> (MediaBrowserService, la misma puerta de Android Auto): Android levanta Mochy en segundo plano sin mostrar nada. La
> app se abre solo si a los ~4 s sigue sin contestar (o si Mochy no tiene ese servicio). La conexión se suelta sola a
> los 10 min sin pedidos. Para videos o cuando hay que interactuar, se sigue abriendo la app como antes.

> **1.4 (21/12/2026): módulo TMPlayer.** Claude pone videos de Telegram en el celular con TMPlayer
> (`telegram_celular`: un post, o el más nuevo de un canal público que calce con lo buscado) y abre «Seguir viendo»
> (`seguir_viendo_celular`). Orden nueva del celular `tmplayer {abrir: continue|search}`; `abrir` con `app: tmplayer`
> solo acepta enlaces de t.me. El conector 1.4 suma además `videos_telegram`, `telegram_tele` por canal y
> `seguir_viendo_tele` (la tele sí pone el video directo). Ver `docs/PUENTE-APPS.md`.

## Cómo funciona
```
Claude ──MCP──▶ Conector en Cloudflare (mochi-puente/worker) ──WebSocket──▶ Mochi Puente (celular)
                                                                              ├─▶ Mochy Music (control remoto por 127.0.0.1)
                                                                              ├─▶ Mochi Tube (abre enlaces de YouTube)
                                                                              └─▶ Mochi TV ─▶ teles (Mochi Hija)
```
- **Mochy Music no se toca.** Mochi Puente se vincula con ella como un dispositivo más, con el código de
  «Añadir dispositivo», y usa su propio control remoto (el que usa para la tele y el computador).
- **Por módulos.** Todo lo que depende de cómo está hecha cada app vive en el conector:
  `worker/src/modulos/mochy.js` (rutas del control remoto y tablas de la biblioteca) y
  `worker/src/modulos/youtube.js`. El celular solo sabe hacer cosas genéricas: `http` (llamada firmada a
  Mochy), `sql` (leer la copia de su biblioteca, solo lectura) y `abrir` (un enlace https).
  **Si Mochy cambia por dentro, se arregla el módulo y se publica solo; no hay que reinstalar la app.**
  Solo si Mochy cambia su forma de vincular o de firmar habría que actualizar el APK.
- Sin Telegram ni servidor propio. El conector usa el plan gratis de Cloudflare (Durable Object con
  WebSocket que «hiberna»: mientras no pasa nada no gasta cuota).

## Herramientas que ve Claude
| Mochy Music | Mochi Tube |
|---|---|
| `que_suena`, `ver_cola`, `control` (pausa, siguiente, volumen, aleatorio, repetir, me gusta, radio, dormir…) | `buscar_videos` |
| `buscar_canciones`, `canciones_top_artista` (YouTube Music, sin cuenta) | `abrir_video` (id o enlace) |
| `reproducir`, `poner_a_continuacion`, `agregar_al_final`, `saltar_a`, `quitar_de_cola` | |
| `mis_favoritas`, `mas_escuchadas`, `artistas_favoritos`, `mis_playlists`, `canciones_de_playlist`, `historial`, `buscar_en_mi_biblioteca` | |

## Ponerlo en marcha (una vez)
Con Claude Code en Termux (Ubuntu + ADB conectado al mismo celular):
1. Crea en Cloudflare (gratis) un token con la plantilla **Edit Cloudflare Workers** y copia tu *Account ID*.
2. Baja el script y córrelo **tú** (no Claude): pide las claves sin mostrarlas y hace todo lo demás.
   ```
   curl -fsSL https://raw.githubusercontent.com/h15manuel/mochi-apps/claude/mochi-puente/mochi-puente/configurar.sh -o ~/configurar.sh
   bash ~/configurar.sh
   ```
   Guarda los 3 secretos en GitHub, publica el conector, instala la app por ADB y le carga la dirección y la
   clave directo a la bóveda (receptor `Configurar`, solo para el shell de ADB).
3. En la IA (Claude: *Ajustes › Conectores › Agregar conector personalizado*; ChatGPT: *Ajustes › Aplicaciones y
   conectores › Modo desarrollador › Crear*) pon `https://<worker>/mcp` (en Mochi Puente: «Copiar dirección»).
   Se abre la página con el código: apruébalo en Mochi Puente.
4. En Mochy: *Integración de dispositivos › Añadir dispositivo*; en Mochi Puente toca el módulo
   **Mochy Music** y escribe el código. Activa los permisos que falten.
5. En Android, Mochi Tube tiene que abrir los enlaces de YouTube (el módulo te lleva al ajuste).

Contexto para Claude Code: `claude-code/CLAUDE.md` (cópialo a `~/CLAUDE.md` en el Ubuntu).

## La pantalla
- **Conector de Claude**: punto verde si está en línea; encender o apagar el puente.
- **Módulos**: una tarjeta por app con su ícono y un punto (verde en línea, rosado con aviso, rojo fuera).
  Al tocarla se abre el detalle: vincular Mochy, probar, o el ajuste de enlaces de Mochi Tube.
  Claude ve lo mismo con la herramienta `estado_puente`.
- Para sumar una app: agregarla en `Modulos.java` y crear su módulo en `worker/src/modulos/`.

- **Actualizar**: versión que tienes, si hay una nueva y el botón para instalarla.

## Seguridad
- Cada IA entra con OAuth y se aprueba en el celular (ver 1.6). Sin aprobación no hay token; el interruptor de cada IA
  y el de sus teles se revisan en Cloudflare en cada llamada. Solo el celular (con `PHONE_KEY`) aprueba y maneja los
  interruptores: una tele conectada directo no puede.
- Ya no existe dirección con clave: sin la aprobación en el celular no hay acceso. Sin la `PHONE_KEY` nadie puede
  hacerse pasar por el celular. Las dos son secretos del Worker, puestos desde los secretos de GitHub.
- En el celular, la clave del conector y la clave del vínculo con Mochy van cifradas con el almacén de
  Android (`Boveda`). Las llamadas a Mochy van firmadas (HMAC) y solo por 127.0.0.1.
- `sql` solo acepta lecturas y corre sobre una copia de solo lectura de la biblioteca.
- `abrir` solo acepta enlaces https. El registro no guarda claves ni lo que escuchas.
- Para cortar todo: apaga el puente, o en Mochy desvincula «Mochi Puente», o cambia los secretos.

## Límites conocidos
- Mochy tiene que poder abrirse: si está cerrada del todo, Mochi Puente la abre (por eso pide «mostrar
  sobre otras apps»).
- Las búsquedas de YouTube Music/YouTube usan la API interna de Google sin cuenta: si Google la cambia, se
  arregla `worker/src/modulos/ytmusic.js` (la versión del cliente se manda desde ahí; las rutas permitidas, en `BusquedaYt.java`).

## Cambios
- **1.8** (22/12/2026): **botón Moment (corazón) del JBL como atajo.** En JBL One se deja el Moment con una radio que nunca
  escuches; en Mochi Puente › «Botón Moment del parlante» se activa y se toca «Aprender» (y se aprieta el corazón). Desde
  ahí, cada vez que lo aprietas, Mochi Puente corta esa radio y carga en el parlante una mezcla de 80 canciones con tus
  gustos de Mochy (favoritas + más escuchadas), armada en el celular, sin internet ni conector y sin abrir Mochy.
  Bajo consumo: el parlante avisa por UPnP (GENA) cuando cambia lo que suena; receptor solo en el Wi-Fi, solo del
  parlante, con ruta secreta; suscripción renovada con alarma no exacta cada 25 min. Diseño de un agente ECC (architect).
  Por ADB: `am broadcast -n com.mochi.puente/.Configurar --es moment activar|aprender|probar|apagar`.
- **1.7.4 + conector 1.8.2** (22/12/2026, revisión de seguridad con agentes ECC):
  - **Crítico arreglado:** una IA solo se presenta como Claude/ChatGPT/Gemini si TODAS sus direcciones de vuelta son de
    ese proveedor (hosts exactos). Antes, mezclar una dirección de Claude con otra ajena mostraba «Claude quiere conectarse».
  - **Ventana para conectar IA:** el conector solo acepta registrar o conectar IA nuevas durante 10 min después de tocar
    «Conectar una IA» en la app (se cierra sola al aprobar). Fuera de ella, nadie puede mandarte solicitudes.
  - La notificación muestra el sitio al que vuelve la IA, y aprobar desde ella exige el celular desbloqueado. Los botones
    Aprobar no aceptan toques a través de ventanas superpuestas.
  - **CI:** NewPipe se compila antes de preparar la firma (código de terceros nunca ve la llave) y desde un commit fijo;
    el conector se publica solo desde main.
  - Parlante: solo equipos sin salida de video (una tele Chromecast no se puede manejar por aquí: tiene su propio permiso).
  - `tecla_tele`: «select» una sola vez por orden. La conexión con el conector siempre va cifrada (wss).
- **1.7.3** (22/12/2026): el parlante usa **AAC 140 (~130 kbps)** primero: probado el 22/12, el JBL no reproduce ~3 de cada
  10 canciones en Opus 251 (las salta sin aviso; mismo bitrate, frecuencia y canales que las que sí, no se puede predecir).
  Si la primera canción falla igual, se reintenta sola en el otro formato. Opus queda de respaldo.
- **1.7.2 + conector 1.8.1** (22/12/2026): si el parlante está en volumen 0 % o en silencio al poner música, la IA lo
  avisa (antes decía «sonando» y no se oía nada).
- **1.7.1** (21/12/2026): arreglos de la revisión del módulo Parlante (nunca repite una orden ya enviada; el plazo de
  respuesta se cumple aunque el parlante mande latidos; cargas que no se mezclan; direcciones de audio que duran la cola
  entera; solo IPs de la casa) y **pantalla plegable**: cada tarjeta se abre y cierra tocando su título, muestra un resumen
  cerrada y se abre sola si algo necesita atención (una IA esperando aprobación, un permiso que falta).
- **1.7 + conector 1.8.0** (21/12/2026): **módulo Parlante** (JBL Charge 5 Wi-Fi). Mochi Puente lo busca por nombre en el
  Wi-Fi (mDNS), saca el audio con NewPipe Extractor (Opus 251, 160 kbps; AAC 140 de respaldo) y le manda la cola a su
  Chromecast (Default Media Receiver). El parlante toca solo ~5 h; sus botones funcionan. Herramientas: musica_parlante,
  mezcla_parlante (gustos de Mochy), radio_parlante (radio de YouTube Music), agregar_parlante, control_parlante,
  volumen_parlante, que_suena_parlante, apagar_parlante, parlantes. NewPipe se compila en CI (libs/traer-newpipe.sh).
- **1.6.2** (21/12/2026): la notificación «X quiere conectarse» trae los botones **Aprobar** y **Rechazar**: se aprueba
  sin salir del navegador. Gemini abre el inicio de sesión en una ventana emergente que el celular cierra si cambias de app.
- **Conector 1.7.4** (21/12/2026): Gemini cambia su dirección de vuelta entre intentos
  (`oauth-redirect.googleusercontent.com/r/user_bound_custom-mcp-<id>`): se acepta cualquiera de esa forma para un cliente
  registrado con una así. El código va solo a Google y sigue haciendo falta aprobar en el celular.
- **Conector 1.7.3** (21/12/2026): el token de renovación ya no cambia en cada uso (se extiende 60 días): Gemini lo exige
  para no desconectarse. Para Gemini, si no registra solo, se crea su cliente a mano (Client ID y secret en «Ajustes
  adicionales» del diálogo, con su «URI de redireccionamiento»).
- **1.6.1 + conector 1.7.2** (21/12/2026): se **eliminó el enlace antiguo** con clave en la dirección (ruta
  `/mcp/<MCP_KEY>`, su interruptor en la app y el secreto `MCP_KEY`). `configurar.sh` ya no lo genera.
- **Conector 1.7.1** (21/12/2026): **regla de dispositivo** en las instrucciones del servidor (las reciben todas las IA).
  Nacho casi nunca dice dónde: lo nombrado manda; música → siempre el celular; series/anime/películas/Twitch/Kick/Pluto →
  la tele por defecto; videos de YouTube → la tele si está en uso (estado_tele: suena algo o hay una app que no es el
  inicio), si no el celular; pausa/volumen → donde suena algo; la IA dice dónde lo hizo para poder corregirla.
- **1.6 + conector 1.7.0** (21/12/2026): OAuth con aprobación en el celular, interruptor por IA y por teles, enlace
  antiguo con interruptor (ver arriba). Archivos nuevos: `worker/src/acceso.js`, `worker/src/paginas.js`,
  `src/com/mochi/puente/Ias.java`; pruebas en `worker/test/acceso.test.js`.
- **Conector 1.6.0** (21/12/2026, velocidad): `tecla_tele` con `veces` hasta 30 en un solo viaje (Hija 3.9; con una
  Hija vieja sigue de a una); la lista de teles del celular se guarda 60 s (un viaje menos por orden con nombre);
  herramienta nueva **`tiempos_tele`**: las últimas 30 órdenes a teles con el tiempo de cada tramo (total, directo o
  celular, Mamá ↔ tele por Wi‑Fi o Telegram, y en la tele). No guarda argumentos (ni enlaces ni búsquedas).
- **Conector 1.3.0** (21/12/2026, revisión del 20/12; solo Cloudflare, la app del celular no cambia):
  - **Una herramienta por comando de la tele**, con descripción clara y las instrucciones del servidor, para que
    cualquier cliente MCP (Claude, ChatGPT u otro) sepa usarlas sin explicarle nada: `abrir_app_tele`, `twitch_tele`,
    `kick_tele`, `youtube_tele`, `musica_tele`, `buscar_pluto`, `pluto_tele`, `telegram_tele` (más las de antes;
    `abrir_en_tele` queda como forma general).
  - `youtube_tele` → **SmartTube** por enlace: video por id, búsqueda (`results?search_query=`) y «buscar y poner el
    primero» (`&method=play`). `musica_tele` → **Mochy Music** en la tele (`music.youtube.com/watch?v=<id>`).
    `telegram_tele` → **TMPlayer** con posts `t.me/<canal>/<n>`. **Pluto TV siempre por id**: con un nombre se busca
    (`pluto_find` en la tele, que está en el país correcto; si la Hija es vieja, Mochi TV en el celular) y, si hay varios, se pide elegir.
  - Si ninguna app de la tele recibe el enlace, la tele responde error y el conector lo devuelve tal cual (necesita Mochi
    Hija 3.6). Pruebas nuevas en `worker/test/tele.test.js`.
- **1.3** — Módulo **Mochi TV**: Claude maneja las teles (`teles`, `estado_tele`, `captura_tele`, `abrir_en_tele`,
  `apps_tele`, `tecla_tele`, `volumen_tele`, `encender_tele`, `apagar_tele`, `automatico_tele`). Mochi Puente le pasa cada
  pedido a Mochi TV 5.3 (proveedor protegido con permiso de firma: solo apps con la llave `mochi`), que lo manda a la tele
  por Wi‑Fi o Telegram. Lista cerrada de uso diario: Mochi TV y Mochi Hija la vuelven a revisar; nunca claves, vincular,
  instalar ni ajustes. Se corta con «Claude (Mochi Puente)» en Ajustes de Mochi TV.
- **1.2** — Mochi Tube se reconoce con su paquete nuevo `com.mochi.tube` (y el viejo). En el conector, `que_suena`
  muestra bien las próximas canciones.
- **1.1** — Pantalla de módulos (ícono de cada app y si está en línea); herramienta `estado_puente`;
  `configurar.sh` deja todo listo por ADB sin que las claves pasen por Claude; contexto para Claude Code.
- **1.0** — Primera versión: conector MCP con módulos Mochy Music y Mochi Tube; app con vinculación,
  conexión WebSocket, firma del enlace de Mochy y copia de la biblioteca.
