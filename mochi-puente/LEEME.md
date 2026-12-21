# Mochi Puente

**Para qué existe:** para que Nacho le hable a Claude («ponme algo de Ado», «¿qué suena?», «ponme el video
de Hola Soy Germán») y Claude maneje las apps del celular, sin ADB ni depuración.

- Paquete `com.mochi.puente` · Celular (A55) · Android 12 o más nuevo.
- Versión **1.5**.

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
   Guarda los 4 secretos en GitHub, publica el conector, instala la app por ADB, le carga la dirección y la
   clave directo a la bóveda (receptor `Configurar`, solo para el shell de ADB) y deja la dirección para
   Claude en *Descargas › mochi-puente-conector.txt*.
3. En Claude: *Ajustes › Conectores › Agregar conector personalizado* con esa dirección. Borra el archivo.
4. En Mochy: *Integración de dispositivos › Añadir dispositivo*; en Mochi Puente toca el módulo
   **Mochy Music** y escribe el código. Activa los permisos que falten.
5. En Android, Mochi Tube tiene que abrir los enlaces de YouTube (el módulo te lleva al ajuste).

Contexto para Claude Code: `claude-code/CLAUDE.md` (cópialo a `~/CLAUDE.md` en el Ubuntu).

## La pantalla
- **Conector de Claude**: punto verde si está en línea; encender o apagar el puente.
- **Módulos**: una tarjeta por app con su ícono y un punto (verde en línea, ámbar con aviso, rojo fuera).
  Al tocarla se abre el detalle: vincular Mochy, probar, o el ajuste de enlaces de Mochi Tube.
  Claude ve lo mismo con la herramienta `estado_puente`.
- Para sumar una app: agregarla en `Modulos.java` y crear su módulo en `worker/src/modulos/`.

## Seguridad
- Sin la `MCP_KEY` nadie puede usar el conector (la dirección responde 404); sin la `PHONE_KEY` nadie puede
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
  arregla `worker/src/modulos/ytmusic.js`.

## Cambios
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
    (`pluto_find` en la tele, que está en Chile; si la Hija es vieja, Mochi TV en el celular) y, si hay varios, se pide elegir.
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
