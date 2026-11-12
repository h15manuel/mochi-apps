# Mochi TV — registro del proyecto (mamá e hija)

> Texto para pegarle a Claude cuando quieras cambiar algo:
> «Te paso el registro de Mochi TV. Son dos apps Android hechas por Claude que trabajan juntas:
> **Mochi TV** (mamá, en el celular) y **Mochi Hija** (hija, en el Chromecast). Leelo antes de tocar nada.»

Última actualización: 12 de noviembre de 2026 · Mochi TV 2.0 · Mochi Hija 1.5

---

## 1. Qué es cada una

| | **Mochi TV — «mamá»** | **Mochi Hija — «hija»** |
|---|---|---|
| Dónde vive | Celular Samsung Galaxy A55 (Android 16) | Chromecast con Google TV (Android 14, 32 bits) conectado a la TCL |
| Paquete | `com.casita.tele` | `com.casita.hija` |
| Código fuente | `/root/tele-app` (Ubuntu en Termux del A55) | `/root/hija` |
| Cómo se compila | `sh /root/tele-app/build.sh` → `out/Tele.apk` | `sh /root/hija/build.sh` → `out/Hija.apk` |
| Carpeta del proyecto | `/sdcard/Documents/Claude Code/mochi twitch/` (`codigo/`, `apk/`, `firma/`) | ídem |
| Rol | La cara: diseño, avisos, Twitch, decide qué pedir | Las manos: hace lo que solo la tele puede hacer |

**Regla de oro:** la hija hace solo lo que necesita estar en la tele (abrir canales, teclas, capturas, temperatura, automático, despertador). Todo lo demás (dibujar avisos, buscar en Twitch, fotos de canales, historial) lo hace la mamá.

---

## 2. Cómo se comunican

Dos caminos con **la misma clave secreta compartida** (`mailbox_key`, HMAC-SHA256). Nadie sin la clave puede dar órdenes.

### 2.1 Wi‑Fi de casa (rápido)
- La hija escucha en `http://<IP del Chromecast>:8767` (hoy `192.168.1.7`). Solo acepta IPs privadas.
- Orden: `POST /api/<orden>` con cuerpo JSON y encabezados:
  - `X-Tele-Id`: id al azar (6-40 letras/números), no se puede repetir.
  - `X-Tele-Ts`: hora Unix en segundos (vale ±120 s).
  - `X-Tele-Sig`: `hmac_sha256(clave, id + "\n" + ts + "\n" + orden + "\n" + cuerpo)` en hexadecimal.
- `GET /health` → `{"ok":true}` (sin firma).

### 2.2 Fuera de casa: buzón de Telegram
- **Canal privado «Almacenamiento»** (`-1003980742526`), con dos bots administradores:
  - **Bot de la tele** (bot A): lo usa la hija. Además responde `/estado` y `/captura` en tu chat.
  - **@My_galeria_bot** (bot B): lo usa la mamá para dejar órdenes y leer respuestas y avisos.
- Orden (mamá → canal): `{"m": "<json interno>", "s": "<hmac(clave, json interno)>"}`, con el json interno `{"id","cmd","a"(argumentos),"ts"}`.
- Respuesta (hija → canal): `{"re": id, "ok": true, "z": base64(zlib(json))}` o `{"re": id, "ok": false, "e": "motivo"}`. La captura va como **archivo** PNG con el texto `{"re": id, "ok": true}`. Las órdenes y respuestas se borran a los 2 minutos.
- La mamá prueba primero el Wi‑Fi (4 s de espera) y, si no llega, usa Telegram.

### 2.3 Avisos (hija → mamá)
La hija **no dibuja notificaciones**: manda datos cortos firmados al canal, `{"e": "<json>", "s": hmac}`, y la mamá los convierte en notificaciones con tarjeta.

| `ev` | datos | qué muestra la mamá |
|---|---|---|
| `live` | `ch, name, game, viewers` | 🔴 tarjeta con la miniatura del directo, la foto del canal, «Apagar automático» |
| `ended` | `ch, next` | 📴 terminó (y cuál sigue) |
| `open_failed` | `ch` | ⚠️ no se pudo abrir |
| `reboot` | `cut, back` (Unix), `before, now` (°C), `reason`, `shizuku` | ⚡ tarjeta durazno con horarios y temperaturas |
| `alarm` | `time, result` | ⏰ tarjeta de amanecer, «Apagar despertador» |
| `shizuku` | `ok` | 🔑 se cayó o volvió la llave |
| `installed` | `ok, name, version, previous, result` | 📦 la hija se actualizó a sí misma (o ❌ si no) |
| `pulse` | `live[{ch,name,viewers,game}], watching, temp, ram_used_mb, ram_total_mb, auto` | actualiza la **notificación fija** (sin sonido), cada 10 min o cuando cambia quién está en vivo |

Los avisos se borran del canal a las 6 h (el pulso, a los 15 min). La mamá descarta los repetidos y los de más de 24 h.

### 2.4 Touchpad (solo Wi‑Fi)
- La mamá abre un socket TCP a `<IP>:8769`. Primera línea: `hola <id> <ts> <hmac(clave, "touch\n"+id+"\n"+ts)>`, y la tele responde `ok`.
- Después, líneas: `m dx dy` (mover), `w n` (rueda), `b botón 1|0` (apretar/soltar), `c botón` (clic), `k tecla` (`back`, `home`, `up`, `down`, `left`, `right`, `select`, `volume_up`, `volume_down`, `play_pause`, `mute`, `backspace`), `t texto` (sin tildes), `p` (mantener viva la conexión).
- La hija crea un mouse y un teclado virtuales («Mochi Touchpad») con la herramienta `hid -` de Android, a través de Shizuku.

---

## 3. Órdenes que entiende la hija

| Orden | Argumentos | Qué hace |
|---|---|---|
| `state` | — | Estado completo: canal actual, si se reproduce, lista con en vivo/espectadores/fotos, automático, despertador (`time`, `url`, `content`), `settings`, `sys` (RAM y disco), `chan_times` (inicio, fin y duración de cada canal), temperatura de la última hora, Shizuku, versión, `lan` |
| `shot` | — | Captura PNG de la pantalla |
| `open` | `channel` | Abre el canal en Twitch y comprueba que suene (el automático espera `manual_hold_minutes`, 60 por defecto) |
| `key` | `key` | Tecla del control (ver lista del touchpad) |
| `toggle` | `what`: `auto` / `alarm` / `captures` | Invierte el valor (la mamá 1.5 ya no lo usa: manda `set` con el valor que se ve) |
| `resume_auto` | — | Saca la espera por uso manual del automático |
| `set` | cualquiera de: `channels` (lista ≤10), `pluto_alarm_time`, `alarm_url`, `pluto_alarm_enabled`, `auto_enabled`, `screenshot_enabled`, `schedule_enabled`, `schedule_start`, `schedule_end`, `switch_mode` (`priority`/`wait`), `manual_hold_minutes`, `chat_notify` | Cambia ajustes; devuelve el estado |
| `alarm_test` | — | Prueba el despertador ya |
| `open_url` | `url` | Abre un enlace de YouTube, YouTube Music, Pluto TV o Twitch en la tele (lo usa «Compartir») |
| `search` | `q` | Busca en Twitch (la mamá normalmente busca sola) |
| `apps` | `kind` (`music` opcional) | Apps instaladas con `version`, `size_mb` y `ram_mb` (si está abierta); `free_mb` del disco |
| `app_info` | `package` | Ficha: versión, peso (app/datos/caché), RAM ahora y máxima (`VmHWM`), último uso, minutos de uso hoy y en 7 días, fechas, `can_uninstall`, `protected` |
| `app_do` | `package`, `what` (`open`/`stop`/`uninstall`), `confirm` | Abre, detiene o desinstala (desinstalar exige `confirm: true`). Mochi Hija y Shizuku están protegidas; las de sistema no se desinstalan |
| `free_cache` | — | Libera la caché de **todas** las apps (`pm trim-caches`). En este Chromecast `pm clear --cache-only` se cuelga y no borra nada |
| `install` | Wi‑Fi: `POST /api/install`, cuerpo = la APK, misma firma (`hmac(clave, id\nts\ninstall\n + APK)`). Telegram: la APK como archivo con la orden firmada en el texto, `a = {size, sha256}`, hasta 20 MB | Instala con `pm install -r` por Shizuku. Rechaza versiones más viejas, Shizuku, paquetes divididos y si no quedan 400 MB libres. Si es la propia hija responde primero y avisa `installed` al volver |
| `open_app` | `package` | Abre una app |
| `shizuku` | — | Estado de la llave |
| `log` | — | Últimas 60 líneas del registro |
| `card` | `kind` (solo Wi‑Fi) | Vista previa de tarjeta (pruebas) |

---

## 4. Mochi Hija por dentro (`/root/hija/src/com/casita/hija/`)

| Archivo | Qué hace |
|---|---|
| `HijaService` | Servicio permanente; arranca al encender (`BootReceiver`) |
| `Shell` | Órdenes de Android con la llave de Shizuku (`newProcess` por reflexión; un `sh -c` por orden) |
| `Core` | El cerebro: estado, órdenes, Twitch automático, verificación del directo, temperatura cada 2 min, despertador, aviso de reinicio, pulso, horarios de canales, mantener la depuración inalámbrica |
| `Device` | Abrir canales y enlaces, despertar del modo ambiente (`KEYCODE_WAKEUP`), saltar «¿Quién está mirando?» de YouTube, teclas, captura (verifica el PNG), temperatura, RAM y disco, apps |
| `Twitch` | API Helix con token de aplicación |
| `EventSub` | Avisos de Twitch al instante (WebSocket propio, token de usuario que se renueva solo) |
| `Lan` | Servidor Wi‑Fi `:8767` con firma |
| `Telegram` | Buzón, avisos al canal, `/estado` y `/captura` en el chat |
| `Touchpad` | Servidor `:8769` y mouse/teclado virtual |
| `Cards` | Tarjetas dibujadas (solo si `chat_notify` está encendido; hoy apagado) |
| `Apps` | Ficha de cada app (peso, RAM, uso), acciones, liberar caché e instalar APK |
| `Store`, `Log`, `Net` | Guardado JSON, registro, HTTP |

**Datos privados** (dentro de la app, no en el código): `files/config.json` (ajustes), `files/state.json` (estado) y `files/secrets.json` (token del bot A, Twitch client id/secret, token de EventSub, `mailbox_key`, `mailbox_channel`, `owner_chat`). Para tocarlos: la app es depurable → `adb shell run-as com.casita.hija ...`.

**Arrancar el servicio a mano:** `adb shell am broadcast -n com.casita.hija/.BootReceiver -a com.casita.hija.START`.

**Twitch automático:** cada 60 s (cada 10 min si EventSub está conectado) mira tu lista en orden; si el canal abierto terminó, va al inicio y abre el siguiente; en modo `priority` cambia a uno de mayor prioridad que empiece. **El interruptor manda:** solo se apaga con el interruptor (o «Apagar automático» de la notificación). Abrir otra app, un enlace o un canal a mano lo hace *esperar* `manual_hold_minutes` (60) y después vuelve solo; teclas, Atrás/Inicio y el touchpad ya no lo pausan. Si Twitch no confirma el directo, reintenta cada ~2,5 min (hasta 3 veces).

**Después de un reinicio:** si el automático está encendido, la hija borra el canal «confirmado» de antes del corte, espera a que vuelva Shizuku y a que pasen al menos 2 minutos desde el arranque (y 30 s desde Shizuku) y vuelve a abrir el directo que corresponda.

**Despertador:** a la hora elegida → despierta el Chromecast → HDMI‑CEC encendido (espera 3 s) → *One Touch Play* (prende la TCL) → abre el enlace (`alarm_url`: YouTube, YouTube Music o `pluto.tv/live-tv/<canal>`; vacío = Pluto TV en su inicio) y se asegura de que suene → repite *One Touch Play* cada 6 s durante ~1 min (la TCL ignora «cambiar a esta entrada» mientras arranca y se quedaba en su inicio) → deja CEC 2 min más y lo apaga. En el registro queda lo que Android sabe de la fuente activa (`ALARMA CEC tras N pedidos: …`).

## 5. Mochi TV por dentro (`/root/tele-app/`)

| Archivo | Qué hace |
|---|---|
| `assets/index.html` | Toda la pantalla (WebView, Material 3 kawaii, letra Nunito, temas, fondo de pantalla, animaciones) |
| `MainActivity` | Muestra la página y conecta JavaScript ↔ Java (`Tele.call`, `Tele.touch`, `Tele.history`, fondo de pantalla, etc.) |
| `Transport` | Camino Wi‑Fi o Telegram, firma, lectura del buzón, avisos |
| `EscuchaService` | Escucha el buzón siempre (notificación fija con el pulso) |
| `Avisos` + `Cards` | Convierte avisos en notificaciones con tarjeta; historial |
| `PhoneTwitch` | Twitch desde el celular: buscar, fotos, último directo (VOD), cuenta propia con código (`twitch.tv/activate`) para «canales que seguís» |
| `TouchClient` | Conexión del touchpad |
| `ShareActivity` | «Compartir → Abrir en la tele» desde YouTube, YouTube Music y Twitch |
| `InstallActivity` | «Compartir → Instalar en la tele» (o abrir una .apk con Mochi TV) desde Telegram, Archivos, etc. |

Con Telegram la pestaña **Control** se oculta y las otras tres se reparten el ancho de la barra.
| `AccionReceiver` | Botones de las notificaciones |

**Configurar claves en un celular nuevo** (los valores no van en este archivo):
`adb shell am start -n com.casita.tele/.MainActivity --es cfg_token <bot B> --es cfg_key <mailbox_key> --el cfg_channel -1003980742526 --es cfg_lan 192.168.1.7:8767 --es cfg_twitch_id <id> --es cfg_twitch_secret <secret>`

Pestañas: **Inicio** (captura, canal actual, tu lista, atajos, últimos avisos) · **Canales** (buscador con «+ Lista», canales que seguís en vivo, tu lista editable con orden y hora de fin/duración) · **Control** (solo con Wi‑Fi: botones o touchpad) · **Ajustes** (temperatura, RAM, disco, automático, despertador, capturas, personalización, Shizuku).

---

## 6. Otras cosas en la tele

- **Shizuku** (`moe.shizuku.privileged.api`, fork thedjchi 13.7): la llave. Arranca solo, tiene perro guardián y modo TCP. Mochi Hija mantiene encendida la depuración inalámbrica para que pueda volver a arrancar.
- **Twitch para TV** 13.0.0.2 (no la de celular). Ajuste de WebView `WebViewSurfaceControlForTV = Disabled` (en WebView DevTools): así la captura muestra el video y se ve más fluido.
- Ya **no** están: Termux, Termux:Boot, cloudflared, el bot de Python ni la Twitch de celular. El bot viejo se guardó en `/root/tvbot` como referencia.

## 7. Cómo conectarse por ADB
- **Chromecast:** `adb connect 192.168.1.7:<puerto>`. El puerto cambia con cada reinicio; se puede buscar escaneando 30000-50000.
- **Celular:** Opciones de desarrollador → Depuración inalámbrica → vincular con código (`adb pair`), y después el puerto que figura en «Dirección IP y puerto».

## 8. Ideas pendientes
- Avisos de reinicio: mirar si hay un patrón (hora, temperatura).
- El teclado del touchpad no escribe tildes.
- La lista del automático admite hasta 10 canales (cada canal suma suscripciones de EventSub).

## 9. Cómo se compila ahora (copia en `codigo/`)
**Mochi TV 2.0 (mamá) usa Gradle + Jetpack Compose** (proyecto en `codigo/tele-app`), instalado en Termux en `~/build/compose`:
```
cd <copia de codigo/tele-app> && GRADLE_USER_HOME=~/build/compose/gradle-home ~/build/compose/gradle-9.9.1/bin/gradle --no-daemon assembleRelease
# → app/build/outputs/apk/release/app-release.apk (firmado con firma/debug.keystore; otra ruta con MOCHI_KS)
```
Piezas: Gradle 9.9.1, AGP 9.5.1, Kotlin 2.4.21, Compose BOM 2026.09.00, SDK Android 37.2 (`~/build/compose/sdk`, licencias aceptadas con `sdkmanager` 19).
El `aapt2` de Termux (2.19) no lee Android 35+: se usa el oficial de Google (x86_64) con QEMU (`apt install qemu-user libc6-amd64-cross`), envuelto en `~/build/compose/aapt2/arm/aapt2` (`android.aapt2FromMavenOverride`). Primera compilación ~5 min, después ~3,5 min.

**Mochi Hija** sigue sin Gradle:
`codigo/build-mochi.sh` es el mismo `build.sh` con rutas de `~/build` (SDK `android-34.jar`, `r8.jar`) y la llave de `firma/`:
```
sh build-mochi.sh <ruta>/hija Hija 30 com/casita/hija/HijaService "<ruta>/hija-tools/api.jar <ruta>/hija-tools/provider.jar <ruta>/hija-tools/aidl.jar <ruta>/hija-tools/shared.jar"
sh build-mochi.sh <ruta>/tele-app Tele 26 com/casita/tele/MainActivity
```
Por defecto firma con `firma/debug.keystore` de esta carpeta (se puede cambiar con la variable `KS`).

## 10. Cambios
- **Mochi TV 2.0 (12 nov 2026)** — pantalla nativa con Jetpack Compose (Material 3 Expressive, Roboto Flex): Inicio y Canales nativos (captura, canal actual, chips, tus canales, atajos, avisos, buscador, seguidos, lista editable), con fondo de pantalla, tema, desenfoque y grano tomados de Personalización. Control, Ajustes, Apps, Música y Despertador abren la pantalla web de siempre (`ClassicActivity`) directo en esa sección. Kotlin: `MainActivity.kt`, `Screens.kt`, `Ui.kt`, `Theme.kt`; el resto sigue en Java.
- **Mochi TV 1.7 (12 nov 2026)** — diseño Material 3 Expressive (estilo de Cajita): letra Roboto Flex (`assets/robotoflex.woff2`; Nunito queda solo para dibujar las tarjetas de las notificaciones), tarjetas de vidrio con borde fino y esquinas grandes/asimétricas, botones píldora que cambian de forma con muelle, grupos de botones conectados, barra de navegación de vidrio con indicador elástico, etiquetas en mayúsculas y aviso con sombra. Fondo de pantalla, temas y efectos sin cambios. Es una capa de CSS al final de `index.html` («v1.7: Material 3 Expressive»).
- **Mochi Hija 1.5 / Mochi TV 1.6 (12 nov 2026)**
  - Instalar APK a distancia: botón «⬆ Instalar APK» en Apps, o «Compartir → Instalar en la tele». Muestra ícono, versión y qué tiene la tele; barra de avance; por Wi‑Fi sin límite práctico, por Telegram hasta 20 MB. La hija puede actualizarse a sí misma.
  - Apps: cada app muestra versión, peso y RAM; al tocarla, ficha con peso (app/datos/caché), RAM ahora y máxima, último uso, uso hoy/7 días y fechas; botones Abrir, Detener, Desinstalar (con doble toque). «🧹 Liberar caché» para todas las apps.
  - La hija pide sola (por Shizuku) el permiso de estadísticas de uso para leer pesos y tiempos.
- **Mochi Hija 1.4 / Mochi TV 1.5 (12 nov 2026)**
  - Despertador: el botón «Probar» apagaba HDMI‑CEC a los pocos segundos (el bucle del despertador limpiaba CEC mientras la prueba corría en otro hilo); ahora no. «Fuente activa» se repite durante ~1 min para que la TCL pase al HDMI del Chromecast en vez de quedarse en su inicio.
  - Automático: se quitó la pausa sin fin (`remote_auto_paused`) que ponían el touchpad y Atrás/Inicio; abrir algo a mano solo lo hace esperar 60 min y la app muestra hasta qué hora. El chip del inicio ya no lo apaga (si está apagado lo enciende; si está en espera lo reanuda). Interruptores y notificación mandan `set` con valor fijo, no `toggle`.
  - Reinicio: vuelve a abrir el directo solo, 2 min después de arrancar y con Shizuku listo. Reintentos si Twitch no confirma.
  - Mamá: con Telegram, la barra de abajo reparte Inicio, Canales y Ajustes sin hueco.
