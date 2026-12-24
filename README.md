# Mochi Apps

Apps personales de Nacho: cada una resuelve un problema suyo concreto. Las reglas están en `CLAUDE.md`.

| Carpeta | App | Aparato | Estado |
|---|---|---|---|
| `mochi-tv/` + `mochi-hija/` | **Mochi Twitch**: Mochi TV («Mamá», celular) + Mochi Hija (Chromecast y TV-Box) | Celular y teles | `main` |
| `mochi-player/` | **Mochi Play**: anime, películas, series, en vivo, videos y cine. Une Mochi Player y Mochi Guide | Celular y TCL | `main` |
| `mochi-home/` | **Mochi Home**: menú al mantener Home, con Airi | TCL | `main` |
| `mochi-ebook/` | **Mochi Ebook**: launcher y visor PDF/CBZ | Ebook Bigme | `main` |
| `mochi-puente/` | **Mochi Puente**: tus IA manejan tus apps (app + conector) | Celular | `main` |
| `mochi-pavlok/` | **Mochi Pavlok**: despertador y reglas para la pulsera | Celular | `main` |
| `protocolo/` | Contrato y reglas de Mochi Twitch | — | — |
| `docs/` | Claves, historial de Mochi Twitch y registro viejo | — | — |

Mochi Tube tiene su propio repositorio (`h15manuel/Mochitube`). Mochi Guide ya no existe aparte: su código y sus cambios
viejos quedan en el historial de Git.

## Cómo salen los APK
Todo se compila en GitHub Actions. Cada push a `main` compila solo la app cuya carpeta cambió y publica su APK en
**Releases**. Si la compilación falla, el registro queda en la release `fallo-<app>`. No borrar `mochi-play-versiones` ni `versiones-mochi-puente`: las leen las apps para actualizarse.

## Firma
La llave `mochi` (nueva desde el 17/12/2026; reemplazó a `casita`, que quedó expuesta al hacer público el repo) vive **solo** en los secretos de GitHub (desde el 17/12/2026): `MOCHI_KEYSTORE_B64` (el keystore en
base64), `MOCHI_KS_PASS`, `MOCHI_KEY_ALIAS` y `MOCHI_KEY_PASS`. Ya no hay keystores en el repo: si faltan los secretos,
la compilación falla a propósito. El respaldo de la llave está en el teléfono (carpeta `firma/` de cada proyecto).

Se puede cambiar la contraseña del keystore (`keytool -storepasswd` / `-keypasswd`) sin cambiar la firma:
el APK se sigue actualizando sin desinstalar. Lo que **no** hay que hacer es generar una llave nueva.

Los tokens de Telegram/Twitch y la clave del buzón **no** están en el repo: viven cifrados dentro de cada app
y se cargan por ADB. Cómo cargarlos y rotarlos: `docs/CLAVES.md`.
