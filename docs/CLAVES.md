# Claves de Mochi TV y Mochi Hija

## Lo normal: vincular (sin adb)
- **Tele nueva:** abre Mochi Hija; como no tiene claves, queda esperando. En Mochi TV: Ajustes → Dispositivos → «Añadir una tele» → toca la
  tele → revisa que el número sea el mismo → «Sí» en los dos. Recibe su propia clave.
- **Celular nuevo:** en la tele, Mochi Hija → «Vincular un celular», y en Mochi TV el mismo «Añadir una tele»: la tele le pasa sus claves.
  Para lo que solo tiene el celular (token de GitHub, cuenta de Twitch): Dispositivos → «Guardar una copia» en el viejo y «Traer una copia»
  en el nuevo (contraseña tuya, PBKDF2 + AES‑GCM).
- **Fuera de casa con otro celular** (o si reinstalas Mochi TV): la llave nueva de Mochi TV se carga en el secreto `MOCHI_PUENTE_MAMA_PUB`
  de GitHub y se publica el conector. En casa funciona igual sin eso.
- **Renovar la clave de una tele:** Dispositivos → Avanzado (por el Wi‑Fi de casa).

Lo de abajo (adb) queda como respaldo.

**Ninguna clave va en el repositorio.** Viven solo dentro de cada app, cifradas con el almacén de claves de
Android (`Vault`): la llave que las cifra no se puede sacar del aparato, ni por ADB ni con un respaldo.
Mochi Hija ya no es depurable (`run-as` no entra) y las dos apps solo aceptan claves nuevas desde el shell de ADB
(receptor `SetupReceiver` protegido con el permiso `DUMP`: ninguna otra app puede mandarlo).

## Qué clave va en cada app
| Clave | Mochi TV (teléfono) | Mochi Hija (tele) |
|---|---|---|
| Token del bot | `cfg_token` = bot de Mamá | `telegram_token` = bot de la tele |
| Clave del buzón (HMAC) | `cfg_key` | `mailbox_key` — **la misma en las dos** |
| Canal «Almacenamiento» | `cfg_channel` | `mailbox_channel` — el mismo id |
| Tu chat (para `/estado`, `/captura`) | — | `owner_chat` |
| Twitch | `cfg_twitch_id`, `cfg_twitch_secret` | `twitch_client_id`, `twitch_client_secret` |
| Dirección de la tele | `cfg_lan` (ej. `<IP>:8767`) | — |
| Token de GitHub (actualizaciones) | `cfg_github_token` | — |
| Llave ADB para otros aparatos (Control → Agregar) | `adb_key` (RSA 2048, cifrada con `Vault`; va en la copia cifrada) | — |

## Cargar o cambiar claves (solo lo que pases cambia)
Teléfono:
```
adb shell am broadcast -n com.mochi.twitch/.SetupReceiver --es cfg_token 'TOKEN_MAMA' --es cfg_key 'CLAVE_BUZON' --el cfg_channel ID_CANAL --es cfg_twitch_id 'ID' --es cfg_twitch_secret 'SECRETO'
```
Tele:
```
adb shell am broadcast -n com.mochi.twitch.tele/.SetupReceiver --es telegram_token 'TOKEN_TELE' --es mailbox_key 'CLAVE_BUZON' --el mailbox_channel ID_CANAL --el owner_chat TU_ID --es twitch_client_id 'ID' --es twitch_client_secret 'SECRETO'
```
Responde `ok: …` con los nombres cambiados (nunca los valores). Después, en la tele, reiniciar el servicio:
`adb shell am broadcast -n com.mochi.twitch.tele/.BootReceiver -a com.mochi.twitch.tele.START` (o reiniciar el Chromecast).

## Token de GitHub para las actualizaciones
Mochi TV lo usa solo para leer las Releases de este repo y bajar las APK nuevas (la suya y la de la Hija).
1. GitHub → Settings → Developer settings → **Fine-grained tokens** → *Generate new token*.
2. *Repository access*: **Only select repositories** → `mochi-apps`.
3. *Permissions → Repository*: **Contents: Read-only** (Metadata queda en solo lectura sola). Nada más.
4. Elige una fecha de vencimiento (por ejemplo 1 año) y copia el token.
5. Cárgalo en el teléfono:
```
adb shell am broadcast -n com.mochi.twitch/.SetupReceiver --es cfg_github_token 'github_pat_…'
```
Con ese permiso el token no puede escribir, borrar ni ver otros repos. Si se pierde, se revoca en la misma página.
Antes de instalar, Mochi TV comprueba que cada APK tenga la firma «casita» y el paquete correcto.

## Rotar todo (recomendado una vez)
1. **Bots:** en @BotFather → `/revoke` en cada bot → token nuevo.
2. **Twitch:** dev.twitch.tv → tu aplicación → «Nuevo secreto».
3. **Clave del buzón:** genérala tú, por ejemplo en Termux: `openssl rand -hex 32`. La misma va a las dos apps.
4. Carga todo con los dos comandos de arriba. **Primero la tele, después el teléfono** (por Wi‑Fi de casa).
5. Si cambiaste Twitch, en Mochi TV vuelve a conectar tu cuenta (Canales → Conectar mi Twitch).

## Firma de los APK
- Mientras existan los secretos `MOCHI_KEYSTORE_B64`, `MOCHI_KS_PASS`, `MOCHI_KEY_ALIAS` y `MOCHI_KEY_PASS`
  en GitHub, los workflows los usan. Ya están cargados (17/12/2026) y `firma/casita.keystore` salió del repo
  **y de su historial**.
- Cambiar la contraseña del keystore no cambia la firma. Generar una llave nueva sí: no hacerlo sin rotación
  (`apksigner rotate`), o habría que desinstalar.
