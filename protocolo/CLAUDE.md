# Mochi Twitch — reglas del par Mamá + Hija

Mochi Twitch existe para **no perder la racha de Twitch**: deja los directos corriendo solos en las teles.
Son **dos apps que trabajan juntas** y es la única parte del repo con esa regla:

| Carpeta | App | Paquete | Dónde corre |
|---|---|---|---|
| `mochi-tv/` | Mochi TV («Mamá»): cerebro y cara | `com.mochi.twitch` | Celular (Samsung A55, Android 16) |
| `mochi-hija/` | Mochi Hija: ejecutor en la tele | `com.mochi.twitch.tele` | Chromecast con Google TV (Android 14) **y** TV-Box MundoGoTV de la pieza (Amlogic, Android 14, 2 GB) **y** la TCL (Android TV 11, ADB en puerto fijo, sin Shizuku; desde la 3.2) |
| `protocolo/` | El contrato entre las dos (`PROTOCOLO.md`) | — | — |

Este archivo vale además del `CLAUDE.md` general (raíz del repo). **Regla de oro: si cambias una, adaptas la otra
para que la entienda** (ver «Lo que SÍ cruza apps: el protocolo»). El historial de cambios está en
`docs/HISTORIAL-MOCHI-TWITCH.md`.
**En curso (24/12/2026):** (1) hecho en Mochi TV 5.14 / Hija 3.13: núcleo propio siempre activado y órdenes escritas en el bot siempre
apagadas (los ajustes `nucleo` y `bot_orders` se aceptan y se ignoran); el código de Shizuku sale en la etapa 3. (2) hecho en 5.15 / 3.14:
Cloudflare («Casa») al lado de Telegram, vinculación con el mismo número en los dos y pantalla nueva de la Hija. (3) borrar Telegram, solo con el visto bueno de Nacho.

**Una sola Mochi Hija para todos los aparatos.** Lo que cambia entre aparatos son ajustes guardados en cada uno
(`pieza_mode`, `memory_guard`, `device_name`…; ver `protocolo/PROTOCOLO.md` sección 6), nunca otra APK ni otro paquete.
Cada aparato tiene su propia `mailbox_key` (se cargan con `SetupReceiver`). En la TV-Box,
con `pieza_mode`, la Hija **nunca** prende la tele por su cuenta: solo escucha HDMI‑CEC. Única excepción, porque es una
orden explícita: **ENCENDIDO o INICIO en el control del aparato** y «Encender» en Mochi TV (`tv_on`) sí la prenden.
Despertar por Google Home, Cast o una app **no** la prende (One Touch Play queda en 0; la Hija manda `onetouchplay` solo
si el motivo del despertar es `POWER_BUTTON`/`WAKE_KEY` o si `Teclas` vio la tecla en el control real). Desde la 4.5, Mochi TV (Mamá) maneja
**varias teles** (eliges cuál arriba; ver protocolo sección 7); cada tele además entiende órdenes en su bot (`/ayuda`).
Cuando una función nueva depende del aparato, va como ajuste por aparato en la Hija y Mamá lo muestra para la tele elegida.



## Roles: quién hace qué (leer antes de cualquier cambio)
Nacho da solo la idea («quiero música en Spotify», «quiero apagar la tele»). Claude decide qué parte va en cada app
sin que él tenga que explicarlo.

### Mochi Hija (Chromecast) = ejecutor liviano sin interfaz
- **Una sola pantalla, liviana** (rediseñada por pedido de Nacho el 24/12/2026 con el Mochi Diseño): cómo está la tele, vincular un celular
  y el registro. No agregarle más pantallas, menús, librerías ni dependencias. Java plano, sin Gradle, sin Kotlin ni AndroidX; vistas
  armadas en `MainActivity`, sin imágenes.
  `KickPuente` no es una pantalla: es una actividad invisible que abre Kick TV en un canal (Kick no acepta enlaces y
  `am start` no puede mandar el Bundle de su navegación). Solo el shell puede abrirla (permiso `DUMP`).
  **Excepción pedida por Nacho (07/12/2026): `TwitchWeb`**, el navegador de Twitch (ajuste `twitch_web`). Es el único
  WebView permitido: corre en su propio proceso (`:web`), solo existe mientras se ve un directo y se cierra entero al salir.
  Solo mira: **nunca** hace clic en nada de Twitch (cofre de puntos, «seguir», chat…) ni intenta saltar su control
  antibots, para no arriesgar la cuenta por automatización. Lo único que hace: CSS (video grande, chat opcional),
  preferencias del reproductor, `play()` si el video quedó en pausa al cargar, y escuchar (sin tocar) los avisos que
  Twitch le manda a la página (racha, puntos, cofre, Drops) para pasárselos a Mamá.
  **Sesión de Twitch (pedido de Nacho, 10/12/2026):** la guarda **Mamá** cifrada con Vault (solo cookies de twitch.tv; se
  carga compartiendo la exportación de Cookie-Editor o pegándola) y se la pasa a la tele con la orden `twitch_session`,
  **solo por Wi‑Fi** (por Telegram se rechaza), cifrada con AES‑GCM (clave = SHA‑256("mochi-twitch-sesion-v1|" + clave del
  buzón), dato asociado "twsesion|" + id). La Hija la guarda cifrada con Vault (`files/tw_session.pending`) y el navegador la
  importa y borra el archivo. Nunca en registros, avisos, línea de comandos ni Telegram. El adb (`session_b64`) queda de respaldo.
- **Recursos mínimos:** el Chromecast tiene poca RAM y es de 32 bits. Nada de cachés grandes, imágenes en memoria,
  WebView (salvo `TwitchWeb`, ver arriba) ni hilos o consultas de más. Cada orden nueva debe ser una acción corta por ADB (Shizuku) y terminar.
- Hace **solo lo que necesita estar en la tele**: abrir apps, canales y enlaces, mandar teclas, capturar la pantalla,
  leer la temperatura, la RAM y el disco, manejar HDMI‑CEC, instalar APK.
- Hace dos clases de trabajo:
  1. **Órdenes al momento** que manda Mamá (`open`, `key`, `shot`, `open_url`, `app_do`, `install`…).
  2. **Rutinas automáticas, sin que nadie opere**: siguen corriendo aunque Mamá esté cerrada o el teléfono apagado,
     con la **última configuración que mandó Mamá** (`set`, guardada en `files/config.json`). Hoy son:
     - **Twitch automático** (`autoLoop`): revisa la lista cada 60 s (cada 10 min si hay EventSub), abre el primero en
       vivo, cambia por prioridad, reintenta si Twitch no confirma, respeta la espera por uso manual y el horario.
     - **EventSub**: conexión con Twitch que avisa al instante cuando empieza un canal de la lista.
     - **Despertador** (`alarmLoop`): en los días elegidos, a la hora guardada despierta el Chromecast, prende la TCL
       por CEC, cambia a su entrada, abre el enlace y (si está elegido) deja el volumen de la TV en un nivel por CEC.
     - **Temperatura** (`tempLoop`): cada minuto, guarda las últimas 2 horas.
     - **Registro** (`Log`): archivos por día en `files/registro/`, última semana (tope 16 MB), sin claves; Mamá lo pide con `log {hours}`.
     - **Señal de vida y reinicios** (`aliveLoop`, `checkReboot`, `resumeAfterBoot`): detecta cortes, avisa
       con temperaturas y vuelve a abrir el directo cuando Shizuku está listo.
     - **Pulso** (`pulseLoop`): resumen cada 10 min (o al cambiar quién está en vivo) para la notificación fija.
     - **Horarios de canales** (`chan_times`): cuándo empezó y terminó cada directo.
     - **Kick automático** (`kickTick`, desde 2.7): igual que Twitch con su propia lista (`kick_channels`), cuando no hay
       nadie de la lista de Twitch en vivo (Twitch tiene prioridad). API oficial de Kick con `kick_client_id/secret`.
     - **Tele compartida** (`Pieza`, solo si `pieza_mode`; antes «Modo pieza»): escucha HDMI‑CEC; si alguien usa la tele
       en esta entrada, sale del directo, cierra las apps y pone el automático en pausa hasta que quede libre.
     - **Reparto entre teles** (`Peers`, `share_streams`, desde 2.11): anuncia en el canal qué directo muestra y salta
       los que ya muestra otra tele (protocolo sección 8). Nunca dos teles con el mismo directo.
     - **Teclas del control** (`Teclas`, solo con `pieza_mode`, desde 2.18): un `getevent` por Shizuku que avisa cuando
       aprietan ENCENDIDO o INICIO en el control real (no ve `input keyevent`, Google Home ni Cast).
     - **Guardián de memoria** (`Guard`, solo si `memory_guard`): máximo N apps en segundo plano.
     - **Shizuku**: mantiene la depuración inalámbrica encendida y avisa si la llave se cae o vuelve.
     - **Buzón de Telegram**: atiende órdenes, borra mensajes viejos, responde `/estado` y `/captura`.
     - **Arranque y autoactualización**: inicia al encender (`BootReceiver`) y avisa `installed` tras actualizarse.
  Una rutina nueva va en la Hija **solo si tiene que funcionar sin Mamá** (porque depende de la hora, de la tele o de
  Twitch mientras nadie mira). Si no, el trabajo lo hace Mamá y le manda la orden.
- **No dibuja ni decora:** los avisos salen como datos cortos firmados (`live`, `reboot`, `alarm`, `pulse`…).

### Mochi TV / Mamá (celular) = cerebro y cara
- Todo el diseño, las pantallas, las animaciones, las notificaciones con tarjeta y el historial.
- Todo lo pesado que pueda correr en el teléfono: búsquedas y fotos de Twitch, cuenta propia, VOD, avisos,
  convertir datos en texto bonito, decidir qué orden mandar.
- Configura las rutinas de la Hija con `set` y muestra su estado (`state`); no las reemplaza.

### Cómo repartir una idea nueva
1. ¿Qué es lo mínimo que **solo la tele** puede hacer? → una orden o un ajuste corto en la Hija.
2. ¿Tiene que pasar **sin que nadie la use** (a una hora, cuando empieza un directo, al reiniciar)? → rutina en la Hija,
   configurable desde Mamá con `set` y visible en `state`.
3. Todo lo demás (interfaz, búsquedas, textos, decisiones a pedido) → Mamá.
4. Ejemplos: **Spotify** → Hija: abrir enlaces `open.spotify.com` en la app de Spotify; Mamá: botones, Música y
   despertador. **Apagar o prender la tele** → Hija: orden corta por CEC; Mamá: botón. **Apagar la tele a cierta
   hora** → Hija: rutina con la hora guardada; Mamá: el ajuste.

## Lo que SÍ cruza apps: el protocolo
Mochi TV y Mochi Hija trabajan juntas por mensajes firmados (Wi‑Fi o Telegram). El contrato está en
`protocolo/PROTOCOLO.md`. Antes de agregar una función a Mochi TV, preguntarse: ¿la tele tiene que hacer algo
nuevo (abrir otra app, otra tecla, apagar/prender, otro tipo de enlace…)?
Si la respuesta es sí:
1. Actualizar `protocolo/PROTOCOLO.md` (orden/argumento/campo/aviso + fila en el historial, sube `proto`).
2. Implementarlo en `mochi-hija/` (normalmente `Core.java` y `Device.java`) y subir su versión y `PROTO`.
3. Implementarlo en `mochi-tv/` y subir `PROTO` en `AppState.kt`. Debe tolerar una Hija vieja.
4. Un solo commit con las tres cosas, para que nunca quede una mitad.

Ejemplo: «música en Spotify» → la Hija necesita saber abrir enlaces `open.spotify.com` en la app de Spotify
(`open_url` + `alarm_url`), y Mochi TV mostrarlo en Música y en el despertador.

## Firma y secretos
- Ninguna clave en el repo, en el código, en los registros ni en los avisos. Detalle en `docs/CLAVES.md`.
- En el aparato las claves van cifradas con `Vault` (almacén de claves de Android). Solo se cargan con la
  vinculación (mismo número y «Sí» en los dos, solo Wi‑Fi, ver protocolo sección 5; `Vinculo.java` es igual en las dos apps), con la copia cifrada con contraseña
  de Mochi TV, o por ADB con `SetupReceiver` (permiso `DUMP`) como respaldo. Mochi Hija no es depurable.
  No agregar otra forma de cargar claves. Nunca registrar números de vinculación ni claves. Vincular nunca se puede hacer por orden remota ni por la IA.
- Tokens de Telegram/Twitch y la clave del buzón NO van al repo: viven dentro de cada app en su dispositivo.
- **Accesibilidad de la Hija (`Acceso`, desde 3.4):** está vacía a propósito y queda activada para siempre (la Hija se
  activa sola). Cualquier cambio a `mochi-hija/res/xml/acceso.xml` o a `Acceso.java` que le dé capacidades (eventos,
  leer ventanas, gestos, filtrar teclas, `setServiceInfo`) pasa sí o sí por revisión de seguridad.


## Estilo
- **Mismo nombre para lo mismo** en Mochi TV, el bot de la tele y las notificaciones: «activado/desactivado» para
  ajustes, «en pausa» para el automático detenido, «Tele en uso / Tele libre» y «Tele compartida» (nunca «Modo pieza»).
  Textos profesionales y cortos; sin plurales rotos («Cerré 0 apps»): si no hay nada que contar, se dice otra cosa.
- **Consistencia del estado:** la verdad la tiene la Hija (`state`). Mamá muestra lo que devuelve cada orden; mientras la
  tele confirma, un interruptor queda en lo que tocaste (`AppState.cfg`) y vuelve atrás si la tele lo rechaza. Los `set`
  salen de a uno, en orden y fijos a la tele elegida al tocar (`setCfg`). Ninguna función puede contradecir a otra
  (p. ej. con Tele compartida nada despierta el aparato sin antes asegurar One Touch Play apagado).
- Mochi TV tiene **un solo estilo**, el Mochi Diseño (`mochi-player/diseno/DISENO.md`): negro, Quicksand, blanco lleno solo en el botón
  principal y un rosado para detalles. No volver a agregar temas ni selector de estilo.
- **Notificaciones:** una por tele y tema (`Avisos.notify`), que se reemplaza; títulos sin emojis, con ícono propio (`ic_n_*`).
- **Sesión de Twitch única:** para iniciar otra hay que cerrar la que está. Cerrarla la borra en la tele (con las rachas) y en el celular;
  si la tele no contesta, no se da por cerrada.

## Actualizaciones automáticas
- Mochi TV busca las APK nuevas en Releases (`Updater.kt`, token de GitHub de solo lectura) y verifica firma y paquete.
- Mochi TV: cada compilación sube sola (`versionCode = 100 + número de compilación`).
- Mochi Hija: **cada cambio en `mochi-hija/` debe subir `versionName` y `versionCode`** en `AndroidManifest.xml`
  (y `VERSION` en `Core.java`); si no, Mochi TV no la ofrece como actualización.
- **Cada versión lleva sus novedades** en `mochi-tv/NOVEDADES.md` y `mochi-hija/NOVEDADES.md` (primera línea la versión, después «- …» en
  simple): son las notas de la release y lo que ve Nacho antes de actualizar. Sin eso, la compilación falla.
- No cambiar el formato de las etiquetas de release (`mochi-tv-<versión>-b<n>`, `mochi-hija-<versión>-b<n>`).
