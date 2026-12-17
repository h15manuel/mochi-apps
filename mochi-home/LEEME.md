# Mochi Home

Menú que aparece al **mantener Home** en la tele (antes «Panel Casita», paquete `com.casita.atajo`).
Páginas: inicio, cámara, apps, hora, clima, sistema, búsqueda, IPTV… con Airi animada.

## Versión actual: 7.1 (versionCode 27) — 17/12/2026
- Pide el permiso de firma para leer las listas IPTV de **Mochi Player 4.1** (antes cualquier app de la tele podía
  leerlas, con usuario y clave incluidos). Sin cambios de funciones.

## 7.0 (versionCode 26) — 17/12/2026
- **Paquete nuevo: `com.mochi.home`** (antes `com.casita.atajo`), parte del paso de todas las Mochi Apps a
  `com.mochi.*`. Trae todo lo de la 6.17. Android la toma como **otra app**: hay que desinstalar la vieja una vez.
  La vieja no guardaba copia (`allowBackup="false"`), así que se vuelven a cargar a mano: cámara (IP, usuario y clave),
  ciudad del clima, favoritos, temporizadores y recordatorios.
- Abre Mochi Player con su paquete nuevo `com.mochi.player` (Mochi Player 4.0 o más nueva).
- El recuadro de Claude ahora se maneja con `com.mochi.home.CLAUDE` (`herramientas/tele.sh` ya lo usa).
- Desde aquí se compila y firma en GitHub Actions con la llave `mochi` (la 6.17 de la tele estaba firmada con otra llave).

### Pasar de `com.casita.atajo` a la 7.0
```
adb connect <IP de la TCL>:5555
adb uninstall com.casita.atajo
adb install MochiHome-7.0-b<n>.apk
adb shell appops set com.mochi.home APP_AUTO_START allow
adb shell settings get secure enabled_accessibility_services     # anota lo que había
adb shell settings put secure enabled_accessibility_services <lo_que_había_sin_com.casita.atajo>:com.mochi.home/com.mochi.home.HomeKeyService
adb shell settings put secure accessibility_enabled 1
adb shell cmd notification allow_listener com.mochi.home/com.mochi.home.MediaListener
```

## 6.17 (versionCode 25) — 02/12/2026
- **Recuadro de Claude Code** (`ClaudeOsd.java`): tarjeta chica arriba a la derecha, encima de cualquier app (capa de
  accesibilidad, no se puede tocar ni roba el control). Muestra gasto (tokens y minutos de la sesión), porcentaje con
  barra, qué está haciendo y una imagen opcional. Solo se maneja por adb (el receptor exige el permiso DUMP del shell):
  `adb shell am broadcast -a com.casita.atajo.CLAUDE --es gasto "…" --ei pct 40 --es txt "…" [--es img <base64 jpg>]`
  y `--ez ocultar true` para quitarlo. Desde el teléfono: `herramientas/tele.sh <pct> "<texto>" [imagen]` (calcula el gasto solo).
- Se restauró `codigo/res/raw/airi.webp` (faltaba en el código guardado; sacado del APK 6.16).

## 6.16 (versionCode 24) — 14/11/2026
- **Looks automáticos** (Sistema → Airi → Look; después de Halloween vienen los modos):
  **Cada día** (el antiguo «Sorpresa») · **Aleatorio** (otro cada vez que abres el panel) · **Cada hora** ·
  **Según el clima** (☀ ≥29° Pelirroja, ≥22° Rubia, si no Sakura · nublado Menta · lluvia Océano ·
  niebla/nieve Plateada · noche o tormenta Noche). En todos se disfraza igual en Fiestas Patrias, Navidad y Halloween.
  Con clima o sorteo comenta por qué se cambió. Código: `AiriLook.today()` / `byWeather()` / `reroll()`.
- **Airi más viva** (revisada con 2 rondas de 10 min mirando su registro):
  - Arreglado: después de un chiste quedaba **saltando sin parar** (lo de «después» de una animación quedaba en bucle).
  - Anda por la mitad derecha, cerca del panel (`homeMinX`), y al abrir ya no se queda en la orilla izquierda
    (antes el panel todavía no tenía posición y calculaba mal su límite).
  - La mitad de las ocurrencias empiezan con un paseo tranquilo; al cambiar de pestaña camina un poquito.
  - Nuevo: dormita a los 3 min sin tocar nada y despierta al tocar el control; a los 5 min pregunta si abren algo;
    avisa la hora en punto; comenta lo que suena; adivinanzas (pregunta y responde; máx. una cada 2,5 min).
  - Baila sola como máximo cada 90 s (con la tarjeta de música, cada 45 s). Sistema más variado.
  - Registro de lo que hace: `adb logcat -s airi.act`.

## 6.15 (versionCode 23) — 14/11/2026
- **Looks de Airi** (Sistema → sección «Airi» → «Look»): 10 combinaciones de colores de pelo, mechas y polerón
  (Original, Sakura, Rubia, Noche, Plateada, Océano, Pelirroja, Menta, Fiestas Patrias, Navidad, Halloween) y
  **Sorpresa**, que cambia cada día y se disfraza solo en Fiestas Patrias, Navidad y Halloween.
  OK pasa al siguiente; mantener OK vuelve al original. Airi da una vuelta mientras se cambia y comenta su look.
  - No hay hojas extra: `res/raw/airi_mask.bin` marca qué píxel es pelo (1), mechas (2) o polerón (3) y cada look es
    un degradado de 4 colores por zona (`AiriLook.java`). Se recolorea la misma hoja en su lugar, por franjas (~3 MB extra).
  - Para agregar un look: sumar una fila en `AiriLook.STYLES/NAMES/DESC` (o probarlo antes con `herramientas/looks/`).
- **Bailes nuevos** con los mismos cuadros: Saltitos, Pasito, Vueltita (giro tipo carta), Robot, Cueca y Fiesta,
  con rebote al ritmo, balanceo, pasitos, espejo y notas musicales. Fila «Bailar» en Sistema; también baila sola
  de vez en cuando, con música (Spotify, YouTube Music, tarjeta de música) y en septiembre prefiere la cueca.

## 6.14 (versionCode 22) — 11/11/2026
- **Páginas: Inicio · Sistema · Aplicaciones · Tiempo · Clima.** Sistema subió al segundo lugar y la
  **cámara quedó dentro de Sistema**, arriba de todo (fila Cámara + engranaje + ▶ que abre Mochi Player).
- **Abre más rápido al mantener Home:**
  - hay que mantener Home 380 ms en vez de 550 ms (`HomeKeyService.HOLD_MS`);
  - las fuentes del sistema se leen una sola vez;
  - la imagen de Airi (2,9 MB) se decodifica una vez al iniciar el servicio y queda en memoria (~14 MB),
    así que Airi aparece al instante en vez de llegar tarde.
  - Tiempos en el registro: `adb logcat -s atajo.time` (onCreate y primer dibujo, medidos desde que se apretó Home).

### Historial corto
- 6.13: cámara como fila estilo «Internet» en su propia página (2.ª).
- 6.12: igual pero con un recuadro grande en vez de la fila (no gustó).
- 6.11: vista previa con MediaPlayer nativo (no mostraba imagen; descartada).
- 6.10: instalada antes en la tele, sin código guardado (solo diagnósticos de la precarga Media3).
- 6.8: código del ZIP del 10/11/2026 (cámara con Media3).

## Instalar
```
adb connect <IP>:5555   # la IP cambia (DHCP): revisar
adb install -r apk/Mochi_Home_v6.16.apk
```
Primera vez en una tele nueva: ver permisos (APP_AUTO_START, accesibilidad `HomeKeyService`,
notificaciones `MediaListener`) en la sección de abajo.
```
adb shell appops set com.casita.atajo APP_AUTO_START allow
adb shell settings put secure enabled_accessibility_services <lo_que_había>:com.casita.atajo/com.casita.atajo.HomeKeyService
adb shell settings put secure accessibility_enabled 1
adb shell cmd notification allow_listener com.casita.atajo/com.casita.atajo.MediaListener
```

## Compilar y firmar
Necesita: `javac`, `aapt`, `dalvik-exchange`, `zipalign`, `apksigner` y
`/usr/lib/android-sdk/platforms/android-23/android.jar`
(`apt install aapt zipalign dalvik-exchange android-sdk-platform-23`).
```
cp -r codigo ~/build/MochiHome && cp firma/debug.keystore ~/build/MochiHome/
cd ~/build/MochiHome && KS=debug.keystore sh build.sh   # -> out/Panel.apk firmado
```
Firma siempre con `firma/debug.keystore` (ver `firma/datos-firma.txt`).

## Otras carpetas
- `airi/` hoja de animaciones de Airi; `herramientas/` script que generó la de alta resolución.
- `herramientas/looks/`: `mask.py` (genera `airi_mask.bin`), `recolor.py` + `styles.json` (vista previa de looks), `dance_sim.py` (video de los bailes).
- `airi/prompts_ropa_y_bailes.md`: prompts para ChatGPT de trajes nuevos y filas de baile.

## Ojo
- No usar `am force-stop com.casita.atajo`: Android deja el servicio de accesibilidad como «caído».
  Si pasa: quitarlo y volver a ponerlo en `enabled_accessibility_services` (dejando el de Monet).
- La versión para la TV-Box está en `tv/MochiHomeBox` y se genera desde este código con
  `MochiHomeBox/herramientas/adaptar_box.py`.
