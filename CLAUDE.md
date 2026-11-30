# Mochi Apps — reglas del repositorio

Apps personales de entretenimiento de Nacho (Android TV y celular). Cada app vive en su carpeta y se compila sola.

| Carpeta | App | Paquete | Dónde corre | Compila |
|---|---|---|---|---|
| `mochi-tv/` | Mochi TV («Mamá») | `com.casita.tele` | Celular (Samsung A55, Android 16) | Gradle + Compose, `.github/workflows/mochi-tv.yml` |
| `mochi-hija/` | Mochi Hija | `com.casita.hija` | Chromecast con Google TV (Android 14) **y** TV-Box MundoGoTV de la pieza (Amlogic, Android 14, 2 GB) | `build.sh` sin Gradle, `.github/workflows/mochi-hija.yml` |
| `mochi-player/` | Mochi Player | `com.casita.player` | TCL (Android TV 11, 32 bits) | `build.sh` sin Gradle (Media3 en `libs/`), `.github/workflows/mochi-player.yml`; **llave propia** (ver `mochi-player/LEEME.md`) |
| `mochi-home/` | Mochi Home (antes «Panel Casita»: menú al mantener Home) | `com.casita.atajo` | TCL (Android TV 11) | `build.sh` sin Gradle, `.github/workflows/mochi-home.yml`; llave `casita` |
| `mochi-ebook/` | Mochi Ebook (launcher del ebook) | `com.casita.ebook` | Ebook Bigme B751C (tinta Kaleido, Android 11, sin Google) | `build.sh` sin Gradle, `.github/workflows/mochi-ebook.yml`; llave `casita`; `versionCode` = número de compilación; sin INTERNET |

**Una sola Mochi Hija para todos los aparatos.** Lo que cambia entre aparatos son ajustes guardados en cada uno
(`pieza_mode`, `memory_guard`, `device_name`…; ver `protocolo/PROTOCOLO.md` sección 6), nunca otra APK ni otro paquete.
Cada aparato tiene **su propio bot de Telegram** y su propia `mailbox_key` (se cargan con `SetupReceiver`). En la TV-Box,
con `pieza_mode`, la Hija **nunca** prende la tele por su cuenta: solo escucha HDMI‑CEC. Única excepción, porque es una
orden explícita: **ENCENDIDO o INICIO en el control del aparato** y «Encender» en Mochi TV (`tv_on`) sí la prenden.
Despertar por Google Home, Cast o una app **no** la prende (One Touch Play queda en 0; la Hija manda `onetouchplay` solo
si el motivo del despertar es `POWER_BUTTON`/`WAKE_KEY` o si `Teclas` vio la tecla en el control real). Desde la 4.5, Mochi TV (Mamá) maneja
**varias teles** (elegís cuál arriba; ver protocolo sección 7); cada tele además entiende órdenes en su bot (`/ayuda`).
Cuando una función nueva depende del aparato, va como ajuste por aparato en la Hija y Mamá lo muestra para la tele elegida.


## Aislamiento
- Un cambio dentro de una carpeta solo compila y publica esa app. No compartir código entre carpetas.
- Diseño, pantallas y ajustes propios de una app no tocan a las otras.

## Roles: quién hace qué (leer antes de cualquier cambio)
Nacho da solo la idea («quiero música en Spotify», «quiero apagar la tele»). Claude decide qué parte va en cada app
sin que él tenga que explicarlo.

### Mochi Hija (Chromecast) = ejecutor liviano sin interfaz
- **Interfaz mínima a propósito:** pide el permiso de Shizuku, muestra el registro y, para vincular, el código de 6 dígitos. No agregarle pantallas,
  menús, diseño, librerías ni dependencias. Java plano, sin Gradle, sin Kotlin ni AndroidX. Única excepción:
  BouncyCastle para el J‑PAKE de la vinculación (SHA‑256 fijado en `build.sh`; R8 deja solo esas clases).
  `KickPuente` no es una pantalla: es una actividad invisible que abre Kick TV en un canal (Kick no acepta enlaces y
  `am start` no puede mandar el Bundle de su navegación). Solo el shell puede abrirla (permiso `DUMP`).
- **Recursos mínimos:** el Chromecast tiene poca RAM y es de 32 bits. Nada de cachés grandes, imágenes en memoria,
  WebView ni hilos o consultas de más. Cada orden nueva debe ser una acción corta por ADB (Shizuku) y terminar.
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
     - **Registro** (`Log`): archivos por día en `files/registro/`, últimas 48 h, sin claves; Mamá lo pide con `log {hours}`.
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

## Prioridades
1. **Seguridad** (que nadie con el repo o con acceso a la red pueda manejar la tele ni leer claves).
2. **Funcionalidad** (ningún cambio de seguridad puede romper lo que ya funciona).
3. **Diseño**.

## Firma y secretos
- Ninguna clave en el repo, en el código, en los registros ni en los avisos. Detalle en `docs/CLAVES.md`.
- En el aparato las claves van cifradas con `Vault` (almacén de claves de Android). Solo se cargan con la
  vinculación con código (J‑PAKE + AES‑GCM, solo Wi‑Fi, ver protocolo sección 5), con la copia cifrada con contraseña
  de Mochi TV, o por ADB con `SetupReceiver` (permiso `DUMP`) como respaldo. Mochi Hija no es depurable.
  No agregar otra forma de cargar claves. Nunca registrar códigos ni claves.
- Mochi TV, Mochi Hija, Mochi Home y Mochi Ebook se firman con la llave `casita` (SHA‑256 `F6:54:AD:D9:…:50:4E`).
  Mochi Player conserva su llave propia (`mochi-player/firma/player.keystore`, alias `app`). Nunca generar otra: obligaría a desinstalar.
- Temporal en `firma/casita.keystore`; los workflows prefieren los secretos `MOCHI_KEYSTORE_B64`, `MOCHI_KS_PASS`, `MOCHI_KEY_ALIAS`, `MOCHI_KEY_PASS`.
- Tokens de Telegram/Twitch y la clave del buzón NO van al repo: viven dentro de cada app en su dispositivo.

## Estilo
- Textos de la interfaz en español, tuteo rioplatense como hasta ahora («tocá», «elegí»).
- **Mismo nombre para lo mismo** en Mochi TV, el bot de la tele y las notificaciones: «activado/desactivado» para
  ajustes, «en pausa» para el automático detenido, «Tele en uso / Tele libre» y «Tele compartida» (nunca «Modo pieza»).
  Textos profesionales y cortos; sin plurales rotos («Cerré 0 apps»): si no hay nada que contar, se dice otra cosa.
- **Consistencia del estado:** la verdad la tiene la Hija (`state`). Mamá muestra lo que devuelve cada orden; mientras la
  tele confirma, un interruptor queda en lo que tocaste (`AppState.cfg`) y vuelve atrás si la tele lo rechaza. Los `set`
  salen de a uno, en orden y fijos a la tele elegida al tocar (`setCfg`). Ninguna función puede contradecir a otra
  (p. ej. con Tele compartida nada despierta el aparato sin antes asegurar One Touch Play apagado).
- Mochi TV sigue el diseño de Cajita (Material 3 Expressive, tarjetas de vidrio sobre fondo de pantalla, animaciones con muelle).
- Si falla una compilación, el registro queda en la release `fallo-mochi-tv` `fallo-mochi-hija`, `fallo-mochi-player`, `fallo-mochi-home` o `fallo-mochi-ebook`.

## Actualizaciones automáticas
- Mochi TV busca las APK nuevas en Releases (`Updater.kt`, token de GitHub de solo lectura) y verifica firma y paquete.
- Mochi TV: cada compilación sube sola (`versionCode = 100 + número de compilación`).
- Mochi Hija: **cada cambio en `mochi-hija/` debe subir `versionName` y `versionCode`** en `AndroidManifest.xml`
  (y `VERSION` en `Core.java`); si no, Mochi TV no la ofrece como actualización.
- No cambiar el formato de las etiquetas de release (`mochi-tv-<versión>-b<n>`, `mochi-hija-<versión>-b<n>`).
