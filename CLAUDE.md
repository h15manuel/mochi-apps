# Mochi Apps — reglas generales

**Mochi Apps son apps personales, hechas para Nacho y nadie más: cada una resuelve un problema suyo concreto.**
No son productos para otras personas ni hay que pensarlas para «cualquier usuario». Ejemplos de por qué existe cada una:
Mochi Tube porque no hay YouTube Premium, Mochi Twitch para no perder la racha de Twitch, Mochi Ebook porque
el launcher del ebook era malo. Si una idea no resuelve algo de Nacho, no va.

Estas reglas valen para **todas** las apps. Cada app puede tener reglas propias en su carpeta (`LEEME.md`,
`CLAUDE.md`); si chocan, manda la de la app solo en lo suyo.

## Las apps
| Carpeta | App | Paquete | Aparato | Estado |
|---|---|---|---|---|
| `mochi-tv/` + `mochi-hija/` + `protocolo/` | **Mochi Twitch** (Mamá en el celular + Hija en la tele) | `com.mochi.twitch` / `com.mochi.twitch.tele` | Celular A55 · Chromecast · TV-Box | En `main`. **Reglas propias:** `protocolo/CLAUDE.md` |
| `mochi-player/` | **Mochi Play** (anime, películas, series, en vivo, videos y cine; une Mochi Player y Mochi Guide) | `com.mochi.player` | TCL (Android TV 11, 32 bits) · Celular A55 (mismo APK) | En `main`. La carpeta, el paquete y las etiquetas siguen diciendo `player`: de eso dependen la actualización encima, Mochi Puente y Mochi Hija |
| `mochi-home/` | **Mochi Home** (menú al mantener Home, con Airi) | `com.mochi.home` | TCL | En `main` |
| `mochi-ebook/` | **Mochi Ebook** (launcher y visor PDF/CBZ) | `com.mochi.ebook` | Ebook Bigme B751C (tinta, sin Google) | En `main`. Sin INTERNET |
| `mochi-pavlok/` | **Mochi Pavlok** (despertador y reglas por notificación para la pulsera Pavlok 3) | `com.mochi.pavlok` | Celular | En `main` |

Mochi Tube ya no vive aquí: tiene su propio repositorio (`h15manuel/Mochitube`, paquete `com.mochii.tube`).

Una app en prueba entra a esta tabla como «en `main`» solo cuando pasa la etapa 7.

## 1. Todo se compila en GitHub Actions
- **Ninguna app se compila en el teléfono** (Termux) ni hace falta compilar a mano: cada app tiene su workflow
  `.github/workflows/<app>.yml` y solo se dispara si cambió su carpeta.
- Si falla, el registro queda en la release `fallo-<app>`. Las ramas publican compilaciones de prueba; solo `main`
  publica la release de verdad (`<app>-<versión>-b<n>`). No cambiar el formato de esas etiquetas.
- Las pruebas automáticas (emulador, capturas) también corren en Actions.

## 2. Secretos: los de GitHub, para todas
- Las claves que se necesiten al compilar viven en **GitHub → Settings → Secrets** y **cualquier app puede usarlas**
  (`${{ secrets.NOMBRE }}`): llave de firma (`MOCHI_KEYSTORE_B64`, `MOCHI_KS_PASS`, `MOCHI_KEY_ALIAS`,
  `MOCHI_KEY_PASS`), claves de API, etc. Una clave nueva se agrega ahí y se reutiliza; nunca se copia al repo.
- Ojo: una clave metida dentro del APK la puede leer quien tenga el APK. Sirve para claves de API de solo lectura;
  **nunca** para algo que permita manejar un aparato o una cuenta (tokens de Telegram/Twitch, clave del buzón):
  esas viven cifradas en cada aparato (`Vault`) y se cargan ahí. Detalle en `docs/CLAVES.md`.
- Ninguna clave en el código, en los registros ni en los avisos.
- Firma: todas con la llave `mochi` (SHA‑256 `0F:E8:93:72:…:BE:FB:E4:0F`), solo en los secretos `MOCHI_*`. La vieja `casita`
  quedó expuesta (repo público) y no se usa en las apps `com.mochi.*`. Mochi Tube (otro repo) sigue con `casita`.
  Nunca generar una llave nueva sin plan: cambiar la firma obliga a desinstalar.

## 3. Las 7 etapas antes de llegar a `main`
Toda app nueva y todo cambio grande pasa por estas etapas, en orden, en una rama propia:
1. **Idea**: qué problema de Nacho resuelve, en qué aparato y qué app(s) toca.
2. **Diseño**: pantallas y flujo con el lenguaje Mochi (abajo); en Mochi Twitch, además qué va en la Hija, qué en
   Mamá y qué en el protocolo.
3. **Desarrollo** en la rama.
4. **Compilación** en GitHub Actions, sin errores.
5. **Pruebas**: emulador con capturas en Actions y, cuando se pueda, en el aparato real.
6. **Seguridad**: claves, permisos, qué se registra, qué entra a la red; nada se rompe de lo que ya andaba.
7. **Paso a `main`**: versión subida, `LEEME.md` al día, release publicada.
Los arreglos chicos pueden ir directo, pero igual pasan por 4, 5 y 6.

## 4. Prioridades (todas las apps)
1. **Seguridad**: nadie con el repo, un APK o acceso a la red puede manejar un aparato ni leer claves.
2. **Funcionalidad**: ningún cambio puede romper lo que ya funciona.
3. **Diseño**.
Cada app las aplica según lo que hace (Mochi Ebook no tiene red; Mochi Twitch maneja teles).

## 5. Idioma
- **Todo en español chileno, con «tú»**: «toca», «elige», «puedes» (nunca voseo como «tocá», «elegí»).
  Vale para la interfaz, avisos, bots, `LEEME.md`, commits y mensajes de Claude.
- Los textos viejos en voseo se pasan a «tú» al tocar esa pantalla (o en una pasada por app).
- Textos cortos y claros; sin plurales rotos («Cerré 0 apps»); el mismo nombre para lo mismo dentro de una app.

## 6. Diseño: una sola familia
- Todas las apps se tienen que ver **de la misma familia**, como YouTube, YouTube Music y YouTube TV: mismo lenguaje,
  adaptado a cada pantalla (celular, tele, tinta).
- Base actual mientras se define el lenguaje propio: **Material 3 Expressive + Material You** (colores del fondo de
  pantalla donde se pueda), **íconos Material Symbols**, **vidrio** (tarjetas translúcidas), toques **sakura** y
  animaciones con **muelle**. En el ebook, la misma idea sin animaciones ni transparencias (tinta).
- **Pendiente:** definir el lenguaje Mochi propio (colores, tipografía, formas). Cuando exista, va en
  `docs/DISENO.md` y todas lo siguen.

## 7. Aislamiento y versiones
- Cada app vive en su carpeta y se compila sola; un cambio en una carpeta solo compila y publica esa app.
  No se comparte código entre carpetas. Diseño y ajustes de una app no tocan a las otras.
- **Única excepción: Mochi Twitch** (Mamá + Hija). **Antes de tocar `mochi-tv/`, `mochi-hija/` o `protocolo/`, leer
  `protocolo/CLAUDE.md`.** Si cambias una, la otra se adapta en el mismo commit
  (reglas en `protocolo/CLAUDE.md`).
- Cada cambio sube la versión de su app (`versionName` y `versionCode`, o el número de compilación según la app) y
  anota el cambio en su `LEEME.md`.

## 8. Mochi Puente: todas las apps se pueden manejar con Claude
- **Toda app Mochi tiene que ser compatible con Mochi Puente** (app puente en el celular + conector MCP en Cloudflare,
  rama `claude/mochi-puente`): así Nacho le dice a Claude «pon música en la tele» y Claude lo hace. Regla de Nacho, 20/12/2026.
- Cada app que maneje Puente lo hace como un **módulo autorizado**, con su propia identidad y permisos acotados (solo
  las acciones que ese módulo necesita), que se puede revocar sin tocar lo demás.
- **Nada de órdenes libres:** lo que llega de Puente (o de cualquier lado) son acciones con argumentos validados, nunca
  una orden de shell o un texto que se ejecute tal cual.
- **Mochi Hija obedece solo a Mochi TV (Mamá) y al módulo de Mochi Puente. Nadie más.** Plan en `docs/NUCLEO-MOCHI-HIJA.md`.

## Pendiente (acordado, no hecho)
- **Paquetes `com.mochi.*`:** hechos en Mochi Ebook 1.2, Mochi Home 7.0, Mochi Player 4.0, Mochi TV 5.0 y Mochi Hija 3.0
  (cada `LEEME.md`/`README.md` trae los pasos para pasar de la versión vieja). También Mochi Pavlok (`com.mochi.pavlok`).
