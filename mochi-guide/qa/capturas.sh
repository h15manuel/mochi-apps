#!/bin/bash
# Capturas automáticas en un emulador (GitHub Actions): instala la APK, recorre las pantallas principales y guarda PNG.
# Uso: capturas.sh <apk> <carpeta-salida> <telefono|tele>
# No usa datos personales: el emulador arranca vacío (sin biblioteca ni claves); lo que se ve de AniList es público.
set -u
APK="$1"; OUT="$2"; KIND="$3"
PKG=com.mochi.guide
mkdir -p "$OUT"

adb wait-for-device
# Esperar a que Android termine de arrancar.
for _ in $(seq 1 90); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = "1" ] && break; sleep 2; done
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
# El emulador es lento: que no tape la pantalla con avisos de «no responde».
adb shell settings put global hide_error_dialogs 1

if [ "$KIND" = "telefono" ]; then
  # Como el Samsung A55 de Nacho: 1080×2340, densidad 480 y letra al 115 %.
  adb shell wm size 1080x2340
  adb shell wm density 480
  adb shell settings put system font_scale 1.15
  sleep 25 # la interfaz del sistema se reinicia con el cambio de tamaño
fi

adb install -r "$APK" || { echo "No se pudo instalar"; exit 1; }
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS 2>/dev/null || true

n=0
# Si el emulador se cae (pasa a veces en GitHub), se corta enseguida en vez de esperar una hora sin aparato.
vivo() { adb get-state >/dev/null 2>&1 || { echo "El emulador se cayó: corto las capturas"; exit 1; }; }
shot() { # shot <nombre> [espera]
  vivo
  sleep "${2:-6}"
  adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null 2>&1
  sleep 1
  n=$((n + 1))
  adb exec-out screencap -p > "$OUT/$(printf '%02d' $n)-$KIND-$1.png"
  echo "captura $1"
}
abrir() { adb shell am start -n $PKG/.MainActivity --es abrir "$1" >/dev/null; }

adb shell am start -W -n $PKG/.MainActivity >/dev/null
sleep 5

# Biblioteca de ejemplo (la copia de Nacho, sin claves): se deja en la carpeta privada de la app y se importa con la
# importación normal. Rearma las franquicias desde AniList, así que puede tardar varios minutos.
LIB="$(dirname "$0")/biblioteca-ejemplo.json"
DIR=/sdcard/Android/data/$PKG/files
if [ -f "$LIB" ]; then
  adb shell mkdir -p $DIR
  adb push "$LIB" $DIR/qa-import.json >/dev/null
  abrir importar
  for i in $(seq 1 120); do
    vivo
    adb shell "[ -f $DIR/qa-import.done ]" && break
    sleep 10
  done
  echo "Importación: $(adb shell cat $DIR/qa-import.done 2>/dev/null | head -5)"
  adb shell cat $DIR/qa-import.done > "$OUT/importacion-$KIND.txt" 2>/dev/null || true
  # Reiniciar la app para empezar las capturas limpias.
  adb shell am force-stop $PKG
  adb shell am start -W -n $PKG/.MainActivity >/dev/null
fi

shot inicio 12
abrir tab:EXPLORE;   shot explorar 10
abrir tab:CALENDAR;  shot calendario-semana 10
abrir calendario:1;  shot calendario-temporadas 10
abrir calendario:2;  shot calendario-proximamente 10
abrir tab:LIBRARY;   shot biblioteca
abrir ficha:1;       shot ficha 10
# La ficha más abajo: temporadas y episodios.
for _ in 1 2; do
  if [ "$KIND" = "tele" ]; then adb shell input swipe 960 950 960 150 300; else adb shell input swipe 540 2000 540 300 300; fi
  sleep 1
done
shot ficha-abajo 4
abrir "buscar:frieren";  shot busqueda 12
abrir recap;             shot recap 8
# En el teléfono se toca a la derecha (una flecha lo pasaría a «modo teclado» y cambiaría las capturas siguientes).
if [ "$KIND" = "tele" ]; then adb shell input keyevent DPAD_RIGHT; else adb shell input tap 950 1200; fi; shot recap-siguiente 5
adb shell input keyevent BACK; sleep 2
abrir ajustes;       shot ajustes
for g in personalizacion botones avisos respaldo fuentes; do abrir "ajustes:$g"; shot "ajustes-$g"; done

if [ "$KIND" = "tele" ]; then
  # Control remoto: todo con flechas y OK, como con el control de la TV-Box.
  k() { for key in "$@"; do adb shell input keyevent "$key"; sleep 1; done; }
  # Inicio: el foco arranca en «Ficha» del carrusel; → pasa a la serie siguiente.
  abrir tab:HOME; shot tele-inicio-foco 9
  k DPAD_RIGHT; shot tele-carrusel-flecha 3
  # Barra de arriba con el control: ↑ entra, → pasa a Explorar y → a Calendario (en la TV-Box quedaba pegado en Inicio).
  abrir tab:HOME; sleep 4; k DPAD_UP DPAD_RIGHT; shot tele-barra-explorar 1
  k DPAD_RIGHT; shot tele-barra-calendario 1
  k DPAD_LEFT DPAD_LEFT DPAD_DOWN; shot tele-barra-abajo-ficha 2
  k DPAD_LEFT DPAD_DOWN; shot tele-inicio-fila 3
  k DPAD_DOWN DPAD_DOWN; shot tele-inicio-bajado 3
  k DPAD_RIGHT DPAD_RIGHT; shot tele-inicio-sugerencia 2
  k DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP; shot tele-inicio-arriba 3
  k DPAD_CENTER; shot tele-ok 8
  # Ficha con el control: botón principal, pestañas, temporadas, una abierta con episodios y el menú de estado.
  abrir ficha:1; shot tele-ficha-foco 11
  k DPAD_DOWN; shot tele-ficha-pestanas 2
  k DPAD_DOWN; shot tele-ficha-temporada 3
  k DPAD_CENTER; shot tele-ficha-temporada-abierta 7
  k DPAD_DOWN; shot tele-ficha-abierta-1 2
  k DPAD_DOWN; shot tele-ficha-abierta-2 2
  k DPAD_DOWN DPAD_DOWN; shot tele-ficha-episodios 3
  k DPAD_RIGHT; shot tele-ficha-episodio-marcar 2
  k DPAD_DOWN DPAD_DOWN DPAD_DOWN; shot tele-ficha-mas-abajo 3
  k DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP; shot tele-ficha-subiendo 3
  # Temporada que estás viendo: cabecera → estado (menú) → − / + → episodios, todo con flechas.
  abrir tab:HOME; sleep 3; abrir ficha:1; sleep 9; k DPAD_DOWN DPAD_DOWN; shot tele-ficha-cabecera 2
  k DPAD_DOWN; shot tele-ficha-estado 2
  k DPAD_CENTER; shot tele-ficha-menu 3
  k DPAD_DOWN; shot tele-ficha-menu-foco 2
  k BACK; k DPAD_RIGHT; shot tele-ficha-menos 2
  k DPAD_RIGHT; shot tele-ficha-mas 2
  k DPAD_UP; k DPAD_CENTER; shot tele-ficha-abierta-foco 7
  k DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN; shot tele-ficha-episodio-foco 2
  k DPAD_RIGHT; shot tele-ficha-episodio-check 2
  # Sinopsis entera (OK sobre la sinopsis de la cabecera).
  abrir tab:HOME; sleep 3; abrir ficha:1; sleep 9; k DPAD_UP; shot tele-ficha-sinopsis-foco 2
  k DPAD_CENTER; shot tele-ficha-sinopsis 3
  k BACK; shot tele-ficha-sinopsis-vuelta 2
  # Explorar: el buscador con foco y con el teclado (OK).
  abrir tab:EXPLORE; sleep 8; k DPAD_DOWN; shot tele-explorar-foco 2
  k DPAD_CENTER; shot tele-explorar-teclado 4
  k BACK; k DPAD_DOWN; shot tele-explorar-salir 2
  k DPAD_DOWN; shot tele-explorar-tarjeta 2
  # Calendario y Biblioteca con flechas.
  abrir tab:CALENDAR; sleep 9; k DPAD_DOWN DPAD_DOWN DPAD_DOWN; shot tele-calendario-foco 2
  k DPAD_DOWN DPAD_DOWN DPAD_DOWN; shot tele-calendario-abajo 2
  abrir tab:LIBRARY; sleep 7; k DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN; shot tele-biblioteca-foco 2
  k DPAD_DOWN DPAD_DOWN; shot tele-biblioteca-abajo 2
  # Ajustes con flechas (interruptores con aro de foco).
  abrir ajustes:personalizacion; sleep 6; k DPAD_DOWN DPAD_DOWN; shot tele-ajustes-foco 2
  k DPAD_DOWN DPAD_DOWN DPAD_DOWN; shot tele-ajustes-abajo 2
  abrir ajustes:avisos; sleep 6; k DPAD_DOWN DPAD_DOWN DPAD_DOWN; shot tele-ajustes-avisos-foco 2
  # Menos botones: una tarjeta de «También estás viendo» abre la ficha directo en esa temporada; ↓ va al «+» y ↓ al
  # próximo episodio. Atrás en Inicio bajado sube al carrusel.
  abrir tab:HOME; sleep 5; k DPAD_DOWN; shot tele-inicio-tarjeta 2
  k DPAD_CENTER; shot tele-ficha-desde-tarjeta 9
  k DPAD_DOWN; shot tele-ficha-mas-primero 2
  k DPAD_DOWN; shot tele-ficha-proximo-episodio 3
  abrir tab:HOME; sleep 4; k DPAD_DOWN DPAD_DOWN DPAD_DOWN; shot tele-inicio-bajado-2 2
  k BACK; shot tele-inicio-atras-sube 3
  # Tu Recap: las historias con portada (tu anime, top 5, terminadas).
  abrir recap; sleep 8
  for i in 2 3 4 5 6 7 8; do k DPAD_RIGHT; shot "tele-recap-$i" 0; done
  k BACK
fi

# Si la app se cerró sola en algún momento, queda anotado.
timeout 60 adb logcat -b crash -d > "$OUT/cierres-$KIND.txt" 2>/dev/null || true
echo "Listo: $n capturas en $OUT"
