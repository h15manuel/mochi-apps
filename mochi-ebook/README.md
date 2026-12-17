# Mochi Ebook

Launcher liviano para el ebook **Bigme B751C** (tinta Kaleido a color, 1264×1680, Android 11, sin Google).
Reemplaza al de fábrica (`com.xrz.ebook.launcher`, 298 MB, con telemetría). Paquete `com.mochi.ebook`.

## Versión actual: 1.2 — 17/12/2026
- **Paquete nuevo: `com.mochi.ebook`** (antes `com.casita.ebook`), parte del paso de todas las Mochi Apps a
  `com.mochi.*`. Trae todo lo de la 1.1 (panel rápido, barra de Bigme, navegación propia). Android la toma como
  **otra app**: hay que desinstalar la vieja una vez (pasos abajo) y se pierden sus ajustes (favoritos, raíces
  agregadas, apps ocultas, página de cada documento). Los libros no se tocan.

### Pasar de `com.casita.ebook` a la 1.2
```
adb install MochiEbook-1.2-b<n>.apk
adb shell appops set com.mochi.ebook MANAGE_EXTERNAL_STORAGE allow
adb shell cmd notification allow_listener com.mochi.ebook/com.mochi.ebook.MusicListener
adb shell cmd package set-home-activity com.mochi.ebook/.HomeActivity
adb uninstall com.casita.ebook
adb shell input keyevent KEYCODE_HOME
```
Primero se instala la nueva y se deja como inicio; recién después se borra la vieja, para que el ebook nunca
quede sin launcher.

## 1.1 — 30/11/2026
Corrige errores de la 1.0 y reemplaza la barra y el panel de Bigme.
- **Errores**: barra inferior con el texto centrado bajo el icono y toda la columna tocable; el botón Inicio del
  sistema siempre vuelve a la pestaña Inicio; textos en **español neutro** (tú); las carpetas raíz que no existen
  (Documentos, Manga…) ya no aparecen, y en Ajustes hay «Crear carpetas que faltan».
- **Barra superior de Bigme**: Mochi atiende `content://com.xrz.LauncherProvider` (`BigmeBarProvider`):
  `launcher_more` → Panel, `launcher_app` → Apps, `launcher_note` → Archivos; el resto no hace nada.
  Cada llamada queda en `adb logcat -s MochiEbook`.
- **Panel rápido** (botón de la bombilla arriba a la derecha, o ☰ de la barra de Bigme):
  - **Luz**: Brillo y Calidez (0–100 %) con − / + de 5 %; curva `T = 255·(b/100)²` con mínimo visible;
    `cálida = T·calidez`, `fría = T − cálida` por `xrz_system_proxy_service` (códigos 5 y 6). Apagar luz,
    perfiles Sin luz · Día interior · Tarde · Noche · Cama (editables y restaurables) y hasta 6 propios.
  - **Calidez automática por horario** (la Bigme no tiene sensor de luz real): 10 % de día; desde 1 h antes de
    dormir sube cada 30 min (40 %, 70 %) hasta 100 % a la hora de dormir; 100 % de madrugada; 10 % al despertar.
    El brillo no lo toca. Mover la calidez a mano (o un perfil con calidez) lo desactiva; mover el brillo no.
    Usa una alarma exacta solo en cada cambio de tramo y revisa al volver a Inicio: nada corre en segundo plano.
  - **Pantalla**: Refrescar pantalla (120 ms negro y blanco), modo de refresco 0xb0..0xb5 y contraste por paquete
    para la última app de lectura (Mihon o el visor), y acceso al Centro Eink de Bigme si se encuentra.
  - **Sistema**: volumen, rotación (Vertical · Horizontal · Automática) y accesos a Wi‑Fi, Bluetooth, Pantalla,
    Batería y Ajustes de Android.
- **Ajustes**: Luz (automático, horas de dormir y despertar, mínimo visible y calibración), Pantalla e-ink →
  **Prueba de modos** (lee el modo actual, prueba 0xb0..0xb5 en Mochi con un patrón y lo registra), Navegación y
  permisos nuevos.
- **Navegación propia** (`MochiNav`, accesibilidad, opcional): barra flotante Atrás · Inicio · Recientes
  (+ captura), abajo, izquierda o derecha, en tres tamaños; gestos de borde opcionales (derecha = Atrás,
  abajo = Inicio). No lee el contenido de las apps.
- El visor tiene «Refrescar pantalla» en su menú y sigue la rotación elegida.

### Pendiente de confirmar en el aparato
- Si una app normal puede llamar a `xrz_system_proxy_service` y `xrz_display_policy_service`. Si el panel dice
  «ServiceManager bloqueado», prueba `adb shell settings put global hidden_api_policy 1`; si dice que Android no
  entregó el servicio, lo bloquea SELinux y no hay arreglo desde la app.
- Qué valor es cada modo de refresco (HD 256, Regal, Normal, Extremo): usar Ajustes → Pantalla e-ink → Prueba de modos.
- `screen_brightness_cold/warm` se leen al abrir el panel; escribirlos probablemente falle (Android no deja a las
  apps escribir claves no públicas de `Settings.System`), y queda anotado en el registro.

### 1.0
Primera versión: Inicio, Archivos, Apps, visor PDF/CBZ con modos para tinta y Ajustes.

### Para el libro del conductor (PDF lleno de imágenes)
Ábrelo desde Archivos, toca el centro y elige **Grises y contraste** (fotos y texto más definidos) o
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
`ACCESS_NETWORK_STATE` (solo para el icono de Wi‑Fi), `WRITE_SETTINGS` (rotación), `SYSTEM_ALERT_WINDOW`
(opcional: abrir Mochi desde la barra de Bigme aunque esté en segundo plano), el `NotificationListenerService`
`MusicListener` (solo para leer qué música suena) y el servicio de accesibilidad opcional `MochiNav`.

## Instalar y probar (adb)
```
gh release download prueba-mochi-ebook-1.2-b5 -R h15manuel/mochi-apps
adb install -r MochiEbook-1.2-b5.apk
#   si responde INSTALL_FAILED_CONFLICTING_PROVIDER:  adb install -r MochiEbook-1.2-b5-sin-barra.apk
adb shell appops set com.mochi.ebook MANAGE_EXTERNAL_STORAGE allow
adb shell appops set com.mochi.ebook WRITE_SETTINGS allow
adb shell appops set com.mochi.ebook SYSTEM_ALERT_WINDOW allow
adb shell cmd notification allow_listener com.mochi.ebook/com.mochi.ebook.MusicListener
adb shell cmd package set-home-activity com.mochi.ebook/.HomeActivity
adb shell content call --uri content://com.xrz.LauncherProvider --method launcher_more
adb shell settings put secure enabled_accessibility_services com.mochi.ebook/.MochiNav   # solo para la navegación
adb shell settings put secure accessibility_enabled 1
adb logcat -s MochiEbook
```

## Compilar
Java plano, sin Gradle, sin Kotlin, sin AndroidX ni librerías (`minSdk`/`targetSdk` 30). APK de unos 100 KB.
GitHub Actions (`.github/workflows/mochi-ebook.yml`) compila en cada cambio dentro de `mochi-ebook/`:
- en `main` publica `mochi-ebook-<versión>-b<n>`;
- en ramas `claude/**` publica la prerelease `prueba-mochi-ebook-<versión>-b<n>`;
- cada release trae dos APK: la normal y `-sin-barra` (sin el proveedor `com.xrz.LauncherProvider`);
- si falla, el registro queda en `fallo-mochi-ebook`.

El `versionCode` es el número de compilación (`b<n>`), así que cada APK nueva se instala encima de la anterior;
`versionName` se sube a mano en `AndroidManifest.xml`.
A mano: `SDK=<android-34.jar> BT=<build-tools/34.0.0> KS=../firma/casita.keystore BUILD=1 sh build.sh` → `out/Ebook.apk` y `out/Ebook-sin-barra.apk`.
Firma: llave `mochi` (la misma de todas las Mochi Apps, desde la 1.2). No regenerar.

## Código (`src/com/mochi/ebook/`)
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
| `PanelPage`, `Slider`, `Light`, `LightAlarm` | Panel rápido; luz frontal, perfiles y calidez por horario. |
| `Bigme`, `BigmeBarProvider`, `EinkTestActivity` | Servicios de Bigme por binder, barra superior de Bigme y prueba de modos. |
| `MochiNav` | Barra flotante y gestos (accesibilidad, opcional). |
| `PdfOutline` | Lee el índice del PDF a trozos (xref, object streams, destinos con nombre). |
| `Pager`, `Ui`, `Icon`, `Thumbs` | Listas por páginas, piezas de interfaz, iconos de línea y miniaturas. |
| `MusicListener` | NotificationListener solo para poder leer la música. |

## Más adelante (no en esta versión)
Cuando Mochi Ebook ande bien: `adb shell pm disable-user --user 0 com.xrz.ebook.launcher`
(deshacer: `adb shell pm enable com.xrz.ebook.launcher`).
