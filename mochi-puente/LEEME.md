# Mochi Puente

**Para qué existe:** para que Nacho le hable a Claude («ponme algo de Ado», «¿qué suena?», «ponme el video
de Hola Soy Germán») y Claude maneje las apps del celular, sin ADB ni depuración.

- Paquete `com.mochi.puente` · Celular (A55) · Android 12 o más nuevo.
- Versión **1.0** (en prueba, rama `claude/mochi-puente`).

## Cómo funciona
```
Claude ──MCP──▶ Conector en Cloudflare (mochi-puente/worker) ──WebSocket──▶ Mochi Puente (celular)
                                                                              ├─▶ Mochy Music (control remoto por 127.0.0.1)
                                                                              └─▶ Mochi Tube (abre enlaces de YouTube)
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
1. **Cloudflare** (gratis): crea una cuenta. En *My Profile › API Tokens* crea un token con la plantilla
   **Edit Cloudflare Workers**. Copia también tu *Account ID* (aparece en la página de Workers).
2. **Secretos de GitHub** (Settings › Secrets and variables › Actions), nunca en el repo:
   - `CLOUDFLARE_API_TOKEN` y `CLOUDFLARE_ACCOUNT_ID`.
   - `MOCHI_PUENTE_MCP_KEY`: una clave larga al azar (mínimo 24 caracteres).
   - `MOCHI_PUENTE_PHONE_KEY`: otra clave larga al azar, distinta.
3. En Actions corre **«Mochi Puente (conector en Cloudflare)»** (o se corre solo al llegar a `main`).
   El aviso final dice la dirección, algo como `https://mochi-puente.tu-cuenta.workers.dev`.
4. **En Claude:** Ajustes › Conectores › Agregar conector personalizado, con la dirección
   `https://mochi-puente.tu-cuenta.workers.dev/mcp/<MOCHI_PUENTE_MCP_KEY>`.
5. **En el celular:** instala Mochi Puente, escribe la dirección del Worker y la `MOCHI_PUENTE_PHONE_KEY`, Guardar.
6. **Vincular con Mochy:** en Mochy, *Integración de dispositivos › Añadir dispositivo*; escribe el
   «Código de modo vinculación» en Mochi Puente › Vincular.
7. Activa los permisos de la pantalla (notificaciones, **mostrar sobre otras apps** para que pueda abrir
   Mochy y Mochi Tube solo, batería sin restricciones) y toca **Encender el puente**.
8. Para videos: en Android, Mochi Tube tiene que estar como app para abrir los enlaces de YouTube.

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
- **1.0** — Primera versión: conector MCP con módulos Mochy Music y Mochi Tube; app con vinculación,
  conexión WebSocket, firma del enlace de Mochy y copia de la biblioteca.
