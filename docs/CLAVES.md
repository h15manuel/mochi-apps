# Claves de Mochi TV y Mochi Hija

## Lo normal: vincular con un código (sin adb)
- **Tele nueva:** abrí Mochi Hija; como no tiene claves muestra «Vincular con Mochi TV», un código y su IP.
  En Mochi TV: Ajustes → Vincular → «Vincular tele nueva» (o el aviso «Tele nueva encontrada»). Mochi TV la busca
  sola en el Wi‑Fi y muestra su nombre: solo escribís el código. Listo.
- **Celular nuevo:** en la tele, Mochi Hija → «Vincular un celular». En Mochi TV: «Traer las claves desde mi tele» → código.
  Para las claves que solo tiene el celular (bot de Mochi TV, token de GitHub): Ajustes → «Exportar copia cifrada»
  en el celular viejo, e «Importar copia cifrada» en el nuevo (contraseña tuya, PBKDF2 + AES‑GCM).
- **Primera vez:** para que Mochi TV pueda configurar teles nuevas con TODAS las claves, hacé una vez
  «Traer las claves desde mi tele» con la tele que ya funciona (guarda una copia cifrada del bot de la tele, etc.).
- **Cambiar la clave del buzón:** Ajustes → «Cambiar clave del buzón» (por Wi‑Fi de casa).

Lo de abajo (adb) queda como respaldo.

**Ninguna clave va en el repositorio.** Viven solo dentro de cada app, cifradas con el almacén de claves de
Android (`Vault`): la llave que las cifra no se puede sacar del aparato, ni por ADB ni con un respaldo.
Mochi Hija ya no es depurable (`run-as` no entra) y las dos apps solo aceptan claves nuevas desde el shell de ADB
(receptor `SetupReceiver` protegido con el permiso `DUMP`: ninguna otra app puede mandarlo).

## Qué clave va en cada app
| Clave | Mochi TV (teléfono) | Mochi Hija (tele) |
|---|---|---|
| Token del bot | `cfg_token` = bot de Mamá (@My_galeria_bot) | `telegram_token` = bot de la tele |
| Clave del buzón (HMAC) | `cfg_key` | `mailbox_key` — **la misma en las dos** |
| Canal «Almacenamiento» | `cfg_channel` | `mailbox_channel` — el mismo id |
| Tu chat (para `/estado`, `/captura`) | — | `owner_chat` |
| Twitch | `cfg_twitch_id`, `cfg_twitch_secret` | `twitch_client_id`, `twitch_client_secret` |
| Dirección de la tele | `cfg_lan` (ej. `192.168.1.7:8767`) | — |
| Token de GitHub (actualizaciones) | `cfg_github_token` | — |
| Llave ADB para otros aparatos (Control → Agregar) | `adb_key` (RSA 2048, cifrada con `Vault`; va en la copia cifrada) | — |

## Cargar o cambiar claves (solo lo que pases cambia)
Teléfono:
```
adb shell am broadcast -n com.casita.tele/.SetupReceiver --es cfg_token 'TOKEN_MAMA' --es cfg_key 'CLAVE_BUZON' --el cfg_channel ID_CANAL --es cfg_twitch_id 'ID' --es cfg_twitch_secret 'SECRETO'
```
Tele:
```
adb shell am broadcast -n com.casita.hija/.SetupReceiver --es telegram_token 'TOKEN_TELE' --es mailbox_key 'CLAVE_BUZON' --el mailbox_channel ID_CANAL --el owner_chat TU_ID --es twitch_client_id 'ID' --es twitch_client_secret 'SECRETO'
```
Responde `ok: …` con los nombres cambiados (nunca los valores). Después, en la tele, reiniciar el servicio:
`adb shell am broadcast -n com.casita.hija/.BootReceiver -a com.casita.hija.START` (o reiniciar el Chromecast).

## Token de GitHub para las actualizaciones
Mochi TV lo usa solo para leer las Releases de este repo y bajar las APK nuevas (la suya y la de la Hija).
1. GitHub → Settings → Developer settings → **Fine-grained tokens** → *Generate new token*.
2. *Repository access*: **Only select repositories** → `mochi-apps`.
3. *Permissions → Repository*: **Contents: Read-only** (Metadata queda en solo lectura sola). Nada más.
4. Elegí una fecha de vencimiento (por ejemplo 1 año) y copiá el token.
5. Cargalo en el teléfono:
```
adb shell am broadcast -n com.casita.tele/.SetupReceiver --es cfg_github_token 'github_pat_…'
```
Con ese permiso el token no puede escribir, borrar ni ver otros repos. Si se pierde, se revoca en la misma página.
Antes de instalar, Mochi TV comprueba que cada APK tenga la firma «casita» y el paquete correcto.

## Rotar todo (recomendado una vez)
1. **Bots:** en @BotFather → `/revoke` en cada bot → token nuevo.
2. **Twitch:** dev.twitch.tv → tu aplicación → «Nuevo secreto».
3. **Clave del buzón:** generala vos, por ejemplo en Termux: `openssl rand -hex 32`. La misma va a las dos apps.
4. Cargá todo con los dos comandos de arriba. **Primero la tele, después el teléfono** (por Wi‑Fi de casa).
5. Si cambiaste Twitch, en Mochi TV volvé a conectar tu cuenta (Canales → Conectar mi Twitch).

## Firma de los APK
- Mientras existan los secretos `MOCHI_KEYSTORE_B64`, `MOCHI_KS_PASS`, `MOCHI_KEY_ALIAS` y `MOCHI_KEY_PASS`
  en GitHub, los workflows los usan. Cargalos y después avisá a Claude para sacar `firma/casita.keystore` del repo
  **y de su historial**.
- Cambiar la contraseña del keystore no cambia la firma. Generar una llave nueva sí: no hacerlo sin rotación
  (`apksigner rotate`), o habría que desinstalar.
