# Mochi Ebook

Launcher liviano para el ebook **Bigme B751C** (tinta Kaleido a color, 1264×1680, Android 11, sin Google).
Reemplaza al de fábrica (`com.xrz.ebook.launcher`, 298 MB, con telemetría). Paquete `com.casita.ebook`.

## Versión actual: 1.0 — 30/11/2026
Primera versión.
- **Inicio**: hora grande, fecha en español, batería y Wi‑Fi; **Leyendo ahora** (portada, título, página y
  barra de progreso; tocar = seguir) con los recientes debajo; **Manga · Mihon** (abre `app.mihon`);
  **música** (solo si suena algo, con ⏮ ⏯ ⏭); **almacenamiento** interno y SD; **favoritos** (hasta 6).
  Barra fija `Inicio · Archivos · Apps · Ajustes`. Atrás en Inicio no hace nada.
- **Archivos**: raíces (Interno, Descargas, Documentos, Books, Manga, SD y las que agregues), migas de pan,
  Subir, búsqueda por nombre en todo el almacenamiento (en otro hilo, hasta 300 resultados), orden A–Z / fecha /
  tamaño, ocultos sí/no, miniaturas de PDF/CBZ/imágenes en caché. Mantener pulsado: Abrir con… · Renombrar ·
  Borrar · Info · Añadir a inicio (y en carpetas: carpeta de libros, añadir a raíces).
- **Apps**: cuadrícula de 4 columnas por páginas, búsqueda, ocultas por defecto las `com.jxw.*` y las `com.xrz.*`
  (menos ajustes), interruptor «Mostrar ocultas». Mantener pulsado: inicio · info · ocultar.
- **Visor PDF/CBZ** integrado: una página por vez; tercio derecho = siguiente, izquierdo = anterior, centro = menú;
  volumen pasa página; deslizar también. Ajuste a lo ancho (por defecto) o página entera, **recorte automático de
  márgenes**, zoom con pellizco (vuelve a renderizar nítido lo visible). **Modos para tinta**: Normal,
  **Grises y contraste** (niveles + curva) y **Texto nítido** (umbral). Modo, ajuste, recorte y página se guardan
  por documento. Ir a página, **índice** del PDF si lo tiene (si no, miniaturas por páginas). Pantalla completa y
  pantalla encendida mientras lee. Solo la página actual, la anterior y la siguiente en memoria.
- **Ajustes**: modo/ajuste/recorte por defecto, 12/24 h, carpeta de libros, carpetas raíz, apps ocultas, estado
  de permisos, accesos a Ajustes de Android, Wi‑Fi y Pantalla, «Versión x.y (build n)».

### Para el libro del conductor (PDF lleno de imágenes)
Abrilo desde Archivos, tocá el centro y elegí **Grises y contraste** (fotos y texto más definidos) o
**Texto nítido** (páginas de solo texto). Con **Recortar márgenes** las páginas aprovechan todo el ancho.
Queda guardado para ese PDF.

## Diseño para tinta
Fondo blanco, texto negro, tarjetas con borde de 2 dp y esquinas de 12 dp, sin sombras, iconos de línea
dibujados en código. **Nada animado**: sin transiciones de ventana (`windowAnimationStyle=@null`,
`overridePendingTransition(0,0)`), sin ripple (fondos planos con estado pulsado instantáneo), sin scroll:
todas las listas van **por páginas** (‹ › o deslizar). Sin cursor parpadeante en los campos de texto.
Un solo acento de color (rojo profundo) y poco.

## Permisos
Sin **INTERNET** (el build falla si aparece). `MANAGE_EXTERNAL_STORAGE`, `QUERY_ALL_PACKAGES`,
`ACCESS_NETWORK_STATE` (solo para el icono de Wi‑Fi) y el `NotificationListenerService` `MusicListener`
(solo para leer qué música suena). Si falta alguno, Inicio/Archivos/Ajustes lo avisan y llevan al ajuste.

## Instalar y probar (adb)
```
gh release download prueba-mochi-ebook-1.0-b1 -R h15manuel/mochi-apps
adb install -r MochiEbook-1.0-b1.apk
adb shell appops set com.casita.ebook MANAGE_EXTERNAL_STORAGE allow
adb shell cmd notification allow_listener com.casita.ebook/com.casita.ebook.MusicListener
adb shell cmd package set-home-activity com.casita.ebook/.HomeActivity
adb shell input keyevent KEYCODE_HOME
```
Volver al launcher de fábrica: `adb shell cmd package set-home-activity com.xrz.ebook.launcher/<actividad>`
o elegirlo en Ajustes → Apps → Apps predeterminadas → App de inicio.

## Compilar
Java plano, sin Gradle, sin Kotlin, sin AndroidX ni librerías (`minSdk`/`targetSdk` 30). APK de unos 100 KB.
GitHub Actions (`.github/workflows/mochi-ebook.yml`) compila en cada cambio dentro de `mochi-ebook/`:
- en `main` publica `mochi-ebook-<versión>-b<n>`;
- en ramas `claude/**` publica la prerelease `prueba-mochi-ebook-<versión>-b<n>`;
- si falla, el registro queda en `fallo-mochi-ebook`.

El `versionCode` es el número de compilación (`b<n>`), así que cada APK nueva se instala encima de la anterior;
`versionName` se sube a mano en `AndroidManifest.xml`.
A mano: `SDK=<android-34.jar> BT=<build-tools/34.0.0> KS=../firma/casita.keystore BUILD=1 sh build.sh` → `out/Ebook.apk`.
Firma: llave `casita` (la misma de Mochi TV, Hija y Home). No regenerar.

## Código (`src/com/casita/ebook/`)
| Archivo | Qué hace |
|---|---|
| `HomeActivity` | Launcher: barra superior, las 4 páginas y la barra inferior; abrir apps y archivos. |
| `InicioPage` | Leyendo ahora, Mihon, música (`MediaSessionManager`), almacenamiento y favoritos. |
| `FilesPage` / `Fs` | Explorador, búsqueda, raíces y volúmenes. `FilesProvider` entrega archivos a «Abrir con…». |
| `AppsPage` / `Apps` | Cajón de apps. |
| `SettingsPage` / `Store` | Ajustes y estado por documento (SharedPreferences). |
| `ReaderActivity` / `PageView` | Visor: render en un hilo, caché de 3 páginas, zoom con detalle. |
| `Doc` / `PdfDoc` / `CbzDoc` | PDF con `PdfRenderer`, CBZ con `ZipFile` + `inSampleSize`. |
| `Ink` | Modos para tinta y recorte de márgenes. |
| `PdfOutline` | Lee el índice del PDF a trozos (xref, object streams, destinos con nombre). |
| `Pager`, `Ui`, `Icon`, `Thumbs` | Listas por páginas, piezas de interfaz, iconos de línea y miniaturas. |
| `MusicListener` | NotificationListener solo para poder leer la música. |

## Más adelante (no en esta versión)
Cuando Mochi Ebook ande bien: `adb shell pm disable-user --user 0 com.xrz.ebook.launcher`
(deshacer: `adb shell pm enable com.xrz.ebook.launcher`).
