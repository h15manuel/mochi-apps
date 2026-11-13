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
| — | Compilación | Los pull requests compilan con una llave de **depuración** desechable y no publican Releases; `main` sigue firmando con «casita» y publicando. |
