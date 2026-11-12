# Mochi Apps — reglas del repositorio

Apps personales de entretenimiento de Nacho (Android TV y celular). Cada app vive en su carpeta y se compila sola.

| Carpeta | App | Paquete | Dónde corre | Compila |
|---|---|---|---|---|
| `mochi-tv/` | Mochi TV («Mamá») | `com.casita.tele` | Celular (Samsung A55, Android 16) | Gradle + Compose, `.github/workflows/mochi-tv.yml` |
| `mochi-hija/` | Mochi Hija | `com.casita.hija` | Chromecast con Google TV (Android 14) | `build.sh` sin Gradle, `.github/workflows/mochi-hija.yml` |

Próximas: `mochi-home/` (menú de atajos en la tele), `mochi-player/` (reproductor de streams). Cada una con su
carpeta, su workflow con filtro `paths:` y su prefijo de release (`mochi-home-…`).

## Aislamiento
- Un cambio dentro de una carpeta solo compila y publica esa app. No compartir código entre carpetas.
- Diseño, pantallas y ajustes propios de una app no tocan a las otras.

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
- Todas las APK se firman con la llave `casita` (SHA‑256 `F6:54:AD:D9:…:50:4E`). Nunca generar otra: obligaría a desinstalar.
- Temporal en `firma/casita.keystore`; los workflows prefieren los secretos `MOCHI_KEYSTORE_B64`, `MOCHI_KS_PASS`, `MOCHI_KEY_ALIAS`, `MOCHI_KEY_PASS`.
- Tokens de Telegram/Twitch y la clave del buzón NO van al repo: viven dentro de cada app en su dispositivo.

## Estilo
- Textos de la interfaz en español, tuteo rioplatense como hasta ahora («tocá», «elegí»).
- Mochi TV sigue el diseño de Cajita (Material 3 Expressive, tarjetas de vidrio sobre fondo de pantalla, animaciones con muelle).
- Si falla una compilación, el registro queda en la release `fallo-mochi-tv` o `fallo-mochi-hija`.
