# Mochi Apps

| Carpeta | Qué es |
|---|---|
| `mochi-tv/` | **Mochi TV 3.0** («mamá», en el celular). Toda nativa con Jetpack Compose, diseño de Cajita. Se compila sola en GitHub Actions. |
| `mochi-hija/` | **Mochi Hija 1.6** («hija», en el Chromecast). Se compila sola en GitHub Actions (`build.sh`, sin Gradle). |
| `protocolo/` | **El contrato entre Mamá e Hija**: órdenes, avisos y versión del protocolo. |
| `firma/` | Llave **temporal** `casita` (ver abajo). |
| `docs/` | Registro histórico (hasta Mochi Hija 1.5). |
| `CLAUDE.md` | Reglas del repo: aislamiento entre apps y cómo cambiar el protocolo. |

## Cómo salen los APK
Cada push a `main` compila solo la app cuya carpeta cambió y publica su APK en **Releases**
(`MochiTV-3.0-bNN.apk`, `MochiHija-1.6-bNN.apk`). Se instala encima de la versión anterior porque va firmado con la llave `casita` de siempre.
Si la compilación falla, el registro queda en la release **fallo-mochi-tv**.

## Firma: pasar a secretos
Por ahora el workflow usa `firma/casita.keystore`. Para que la llave viva solo en GitHub:
1. *Settings → Secrets and variables → Actions → New repository secret*, crear:
   - `MOCHI_KEYSTORE_B64` — el keystore en base64 (`base64 -w0 casita.keystore`)
   - `MOCHI_KS_PASS`, `MOCHI_KEY_ALIAS` (`casita`), `MOCHI_KEY_PASS`
2. Borrar `firma/casita.keystore` del repo.

Se puede cambiar la contraseña del keystore (`keytool -storepasswd` / `-keypasswd`) sin cambiar la firma:
el APK se sigue actualizando sin desinstalar. Lo que **no** hay que hacer es generar una llave nueva.

Los tokens de Telegram/Twitch y la clave del buzón **no** están en el repo: viven cifrados dentro de cada app
y se cargan por ADB. Cómo cargarlos y rotarlos: `docs/CLAVES.md`.

## Historial de cambios
| Versión | App | Cambio |
|---|---|---|
| 3.9 | Mochi TV | Las fotos de los streamers ya no se cruzan: cada foto se recarga al cambiar de canal, cada fila queda amarrada a su canal y la caché en disco usa un nombre único (SHA‑256 de la dirección). |
| 4.0 | Mochi TV | Vincular con código de 6 dígitos (tele nueva / celular nuevo), copia cifrada con contraseña, «Cambiar clave del buzón», funciona solo por Wi‑Fi si aún no tiene su bot. |
| 2.3 | Mochi Hija | Pantalla «Vincular con Mochi TV» con código y anuncio mDNS; recibe o entrega claves por J‑PAKE + AES‑GCM; Telegram encendido por defecto si hay token; orden `rotate_key`. Compila con R8 (BouncyCastle recortado). |
| — | Compilación | Los pull requests compilan con una llave de **depuración** desechable y no publican Releases; `main` sigue firmando con «casita» y publicando. |
| 2.11 | Mochi Hija | **Reparto entre teles**: nunca dos teles con el mismo directo (la segunda abre el siguiente en vivo). «Modo pieza» pasa a ser **Tele compartida** con textos claros; el historial CEC viejo ya no cuenta al arrancar (falsos «prendieron la tele» y avisos de One Touch Play); despertar el aparato asegura One Touch Play apagado; no se reinstala con la misma versión; espera y reintenta si Telegram pide calma (429/502); ignora en silencio lo que en el canal es de otra tele. |
| 4.7 | Mochi TV | Consistencia del estado: los interruptores quedan en lo que tocaste mientras la tele confirma y vuelven atrás si la rechaza; los ajustes salen de a uno, en orden y a la tele elegida; cambiar de tele varias veces seguidas pide estado y captura solo a la última; no se ofrece otra vez la actualización de Mochi Hija mientras se reinicia; si el Wi‑Fi falló hace poco, prueba `/health` antes de irse a Telegram; reintenta tras 429/502 de Telegram; sin avisos repetidos al abrir un canal. Textos unificados (Tele compartida, activado/desactivado, Tele en uso / Tele libre) y ajuste «Reparto entre teles». |
| 2.12 | Mochi Hija | El **botón de encendido** prende la tele también con Tele compartida (control físico o Google Home), y orden `tv_on` / `/encender`. Kick prueba tres formas de abrir el directo y recuerda la que funciona en cada aparato. El automático avisa una sola vez cuando se rinde con un canal (tras 3 intentos) y sigue con el resto de la lista. El registro anota qué app quedó en pantalla cuando un directo no arranca y el motivo con que Android despertó o durmió el aparato. |
| 4.8 | Mochi TV | Botón «Encender» en Control (prende la tele en la entrada del aparato elegido). Aviso único cuando el automático se rinde con un canal. |
| 2.13 | Mochi Hija | Kick: prueba las tres formas de abrir en un mismo pedido (antes dos), busca la actividad de Kick también sin «BROWSABLE» o usa su actividad principal, y anota en el registro qué contestó Android y el rastro de Kick cuando no arranca. Un segundo toque sobre el mismo canal mientras se abre ya no lanza otra apertura. |
| 2.14 | Mochi Hija | Kick: ya no da por bueno un directo solo porque Kick suena; comprueba en el registro de Kick que el canal abierto sea el pedido (su inicio reproduce otros directos solo, p. ej. natalan). Cuarta forma de abrir: Kick cerrado del todo y abierto de cero con el enlace. |
| 2.15 | Mochi Hija | **Kick abre directo en el canal** con un puente propio (`KickPuente`, tomado de KickLink 1.0): Kick TV no acepta enlaces, pero sí el «deep link» de su navegación interna, que solo se puede mandar desde una app. Reemplaza las formas anteriores (enlace, actividad, app y enlace), que abrían el inicio de Kick. Si no arranca, reintenta con Kick reiniciado. No hace falta instalar KickLink aparte. Revisión del código de 2.11–2.14: el aviso «Ya estoy abriendo…» ahora sale solo si de verdad hay una apertura en curso (antes bloqueaba 45 s también después de un fallo); al arrancar, la tele pregunta a las otras qué muestran (antes podía repetir un directo hasta 10 min tras un reinicio); el contador de intentos se reinicia al cambiar por prioridad; se borra el ajuste viejo `kick_method`; «Encender» ya no dice «Tele encendida» sin saberlo. |
| 2.16 | Mochi Hija | Pulido de textos: `/estado` y el reparto dicen «activado/desactivado» como el resto (quedaban «encendido/apagado»). |
| 4.9 | Mochi TV | Pulido de consistencia: la tarjeta «Automático» cambia al tocarla y vuelve atrás si la tele lo rechaza (como los interruptores); el estado de una tele ya no puede guardarse en la caché de otra ni borrar su error si cambiás de tele en el medio; «Desactivado» en vez de «Apagado» en el despertador y en los botones de las notificaciones; se quitó código sin uso. |
| 2.17 | Mochi Hija | **Apagar la tele** (`tv_off`, `/apagar`). **Copia de ajustes** (`cfg_export` / `cfg_import`, sin claves). Con Tele compartida recuerda si la tele dijo que está prendida y el botón de encendido ya no la cambia de entrada cuando lo apretaste para apagar. Si Kick se abre pero no entra al canal, el aviso dice que Kick pudo haber cambiado, y el registro anota la versión de Kick. |
| 4.10 | Mochi TV | Inicio muestra **las otras teles** (qué directo tiene cada una; tocá para manejarla). Control: «Encender la tele» y «Apagar la tele». Ajustes → Esta tele: **Copia de ajustes** (guardar, restaurar, o traer listas y despertador de otra tele). Aviso claro cuando Kick cambió por dentro. |
| 2.18 | Mochi Hija | **Tele compartida: la tele se prende solo con ENCENDIDO o INICIO del control de la TV-Box.** Antes el motivo del despertar se leía con un nombre de campo que Android 14 no usa, así que nunca se mandaba la orden de encendido y cada pulsación dejaba «Tele en uso» + «Tele libre» y el automático en pausa. Ahora: (1) One Touch Play sigue en 0, para que Google Home/Cast no prendan la tele; (2) al despertar se lee el motivo (`dumpsys power` o, si no está, «Waking up … reason=» del registro del sistema) y solo con `WAKE_REASON_POWER_BUTTON` o `WAKE_REASON_WAKE_KEY` se manda `cmd hdmi_control onetouchplay`; (3) `Teclas` escucha el control real con `getevent`: INICIO con el aparato despierto y la tele en espera también la prende, y sirve de respaldo para ENCENDIDO; (4) despertar por otra causa ya no marca «Tele en uso»; (5) tras pedir el encendido hay un margen (15 s desde que la tele recibe la orden) en que «la tele está en espera» no cuenta como «Tele libre»; (6) el registro anota siempre el motivo de cada despertar y dormida y si hubo tecla del control, para ver qué motivo produce Google Home/Cast. |
| 2.19 | Mochi Hija | **Encendido por botón: ahora la orden sale.** En la TV-Box (Amlogic, Android 14), con One Touch Play en 0 Android rechaza también `cmd hdmi_control onetouchplay` («oneTouchPlay switch is disabled!»). `oneTouchPlay()` pone el ajuste en 1 solo mientras dura la orden y lo deja **como estaba** (0 con Tele compartida, 1 en el Chromecast); el despertador usa lo mismo sin cambiar sus tiempos. `tvOn()` manda **una** orden (antes dos) y el resultado lo da la tele: hasta 30 s mirando su `power_status` (0 o 2 = encendida), no el texto del comando. Durante un encendido a pedido, Tele compartida no pisa el ajuste ni escribe «Este aparato mandó Text View On…» (salía 7–8 veces). El margen de «no dar la tele por libre» cubre toda la espera (75 s). Si la tele sigue en espera, no queda marcada «en uso». `homeKey()` deja en el registro por qué no hizo nada. `runAlarmQuiet` no cambia. |
| 2.20 | Mochi Hija | **INICIO prende la tele también con la TV-Box dormida.** En la TV-Box la tecla INICIO no despierta el aparato (solo ENCENDIDO lo hace), así que la 2.19 se quedaba esperando un despertar que nunca llegaba. Ahora `homeKey()` despierta el aparato y pide el encendido igual que con ENCENDIDO; varias pulsaciones seguidas dan un solo encendido. |
| 2.21 | Mochi Hija | **Captura de Kick con la imagen real del directo.** En la TV-Box el video de Kick va por la capa de video del chip y `screencap` solo ve un hueco gris. Ahora el hueco se rellena con un fotograma del mismo directo (último trozo de ~2 s del HLS, hasta 720p, decodificado en memoria), sin cartel. Si eso falla, sigue la miniatura de Kick con «Vista previa (~1 min)». |
