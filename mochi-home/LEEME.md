# Mochi Home

Menú que aparece al **mantener Home** en la tele (antes «Panel Casita», paquete `com.casita.atajo`).
Páginas: inicio, cámara, apps, hora, clima, sistema, búsqueda, IPTV… con Airi animada.

## Versión actual: 6.14 (versionCode 22) — 11/11/2026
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
adb connect 192.168.1.8:5555
adb install -r MochiHome-<versión>-b<n>.apk   # bajada de Releases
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
Se compila solo con GitHub Actions (`.github/workflows/mochi-home.yml`) en cada cambio dentro de `mochi-home/` y queda
en Releases como `mochi-home-<versión>-b<n>` (si falla, el registro en `fallo-mochi-home`).
**Cada cambio debe subir `versionName` y `versionCode`** en `AndroidManifest.xml`.
A mano: `SDK=<android-34.jar> BT=<build-tools/36.0.0> KS=../firma/casita.keystore sh build.sh` → `out/Panel.apk`.
Firma: la llave `casita` del repo (`firma/casita.keystore`, SHA-256 F6:54:AD…:50:4E), la misma de siempre. NO regenerar.

## Otras carpetas
- `airi/` hoja de animaciones de Airi; `herramientas/` script que generó la de alta resolución.
