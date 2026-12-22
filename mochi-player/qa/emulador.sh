#!/bin/bash
# Prueba Mochi Player en un emulador (teléfono o tele): capturas + mediciones. Uso: emulador.sh <apk> <carpeta> <telefono|tele>
# 5.1: buscador en español, ficha de anime y cartelera
APK=$1; OUT=$2; T=$3; mkdir -p "$OUT"; R="$OUT/resultado.txt"; P=com.mochi.player; AV1=https://animeav1.com/media/sousou-no-frieren/5
s(){ adb shell "$@" </dev/null | tr -d '\r'; }
cap(){ adb exec-out screencap -p > "$OUT/$T-$1.png"; }
di(){ echo "[$(date +%T)] $*" | tee -a "$R"; }
foco(){ s dumpsys window | grep -m1 mCurrentFocus | sed 's/.* //'; }
abre(){ s am start -a android.intent.action.VIEW -d "$1" -n $P/.PlayerActivity >/dev/null; }
k(){ for x in "$@"; do s input keyevent "$x"; sleep 0.6; done; }
pos(){ s dumpsys media_session | awk '/MochiPlayer com.mochi/{f=1} f&&/state=PlaybackState/{print; exit}' | sed -E 's/.*state=([A-Z_0-9()]+), position=([0-9]+).*/\1 \2/'; }
vivo(){ [ -n "$(s pidof $P)" ] && echo vivo || echo CAIDO; }
# Actualizar desde la 5.1.1 (misma llave): a medias, visto, aviso y doblado tienen que seguir ahí
if [ "$T" = telefono ] && [ -f viejo.apk ]; then
  adb root >/dev/null 2>&1; sleep 3; adb wait-for-device; adb install -r viejo.apk >/dev/null; s am start -n $P/.PlayerActivity >/dev/null; sleep 8
  abre $AV1; sleep 14; for i in 1 2 3 4 5 6; do s input keyevent KEYCODE_MEDIA_FAST_FORWARD; sleep 0.4; done; sleep 4; di "5.1.1, cap. 5 en: $(pos)"; k KEYCODE_MEDIA_PAUSE; sleep 2; k KEYCODE_HOME; sleep 2; s am force-stop $P
  hist(){ s "grep -oE 'name=.recents.>.{0,200}' /data/data/$P/shared_prefs/p.xml" | sed 's/&quot;//g' | cut -c1-200; }   # lo que se estaba viendo, tal cual quedó guardado
  # toca «Seguir» donde esté en la pantalla (sin él no hay medición que valga)
  seguir(){ s uiautomator dump /sdcard/v.xml >/dev/null 2>&1; local b=$(s cat /sdcard/v.xml | grep -oE 'text="Seguir"[^>]*bounds="[^"]*"' | grep -oE '[0-9]+' | tail -4 | tr '\n' ' '); set -- $b; [ $# = 4 ] || { di "«Seguir» NO está en la pantalla"; return 1; }; s logcat -c; s input tap $((($1+$3)/2)) $((($2+$4)/2)); }
  di "historial en la 5.1.1: $(hist)"
  D=/data/data/$P/shared_prefs; U=$(s stat -c %u /data/data/$P); X='<?xml version="1.0" encoding="utf-8" standalone="yes" ?>'
  adb shell "sed -i 's|</map>|<string name=\"vistos\">{\&quot;sousou-no-frieren\&quot;:[\&quot;1\&quot;,\&quot;2\&quot;]}</string></map>|' $D/p.xml; echo '$X<map><string name=\"av1_audio\">DUB</string></map>' > $D/web.xml; echo '$X<map><string name=\"avisos\">{&quot;psyren&quot;:{&quot;t&quot;:&quot;Psyren&quot;,&quot;n&quot;:99}}</string></map>' > $D/avisos.xml; chown $U:$U $D/*.xml; restorecon $D/*.xml"
  di "historial tras preparar: $(hist)"
  adb install -r "$APK" >/dev/null; di "actualizada a: $(s dumpsys package $P | grep -m1 versionName | tr -d ' ') historial: $(hist)"
  s am start -n $P/.PlayerActivity >/dev/null; sleep 9; cap 00-actualizada; W=$(s wm size | grep -oE '[0-9]+x[0-9]+' | tail -1); AN=${W%x*}; AL=${W#*x}
  seguir; sleep 12; s input tap $((AL/2)) $((AN/4)); sleep 1; cap 00b-sigue-doblado; di "Seguir tras actualizar: $(pos)"
  di "guardado: vistos=$(s "grep -c 'name=.vistos.' $D/p.xml") doblado=$(s grep -c DUB $D/web.xml) aviso=$(s grep -c psyren $D/avisos.xml)"
  # cuánto tarda «Seguir» hasta la primera imagen, sin y con la página leída antes
  for m in true false true false true false true false true false; do s am force-stop $P; s am start -n $P/.PlayerActivity --ez qa_sin_antes $m >/dev/null; sleep 7; seguir; sleep 9; di "seguir en frío (sin leer antes=$m): $(s logcat -d -s MochiPlayer | grep -o 'primera imagen.*')"; done
  s am force-stop $P; adb uninstall $P >/dev/null
fi
adb install -r "$APK" >/dev/null; s settings put global hide_error_dialogs 1; s settings put secure immersive_mode_confirmations confirmed; s logcat -c
s am start -n $P/.PlayerActivity >/dev/null; sleep 14; cap 01-inicio; di "inicio: $(vivo) $(foco)"
if [ "$T" = telefono ]; then
  W=$(s wm size | grep -oE '[0-9]+x[0-9]+' | tail -1); AN=${W%x*}; AL=${W#*x}
  s input swipe $((AN/2)) $((AL*3/4)) $((AN/2)) $((AL/3)) 300; sleep 2; cap 02-inicio-abajo
  y=$((AL*94/100)); s input tap $((AN*63/100)) $((AL*925/1000)); sleep 2; cap 03-iptv
  s input tap $((AN*83/100)) $((AL*925/1000)); sleep 2; cap 04-videos
  s input tap $((AN*38/100)) $((AL*925/1000)); sleep 2; cap 05-buscar; s input text boticaria; s input keyevent 66; sleep 10; cap 06-resultados
  s input tap $((AN*20/100)) $((AL*30/100)); sleep 6; cap 06b-ficha-anime; di "ficha de anime: $(vivo)"
  s input keyevent 4; sleep 1.5; cap 06c-vuelve-a-buscar; s input keyevent 4; sleep 1; s input keyevent 4; sleep 2; di "tras Atrás: $(foco)"
  # abrir una película de la cartelera (en la 5.0 cerraba la app)
  s am force-stop $P; s am start -n $P/.PlayerActivity >/dev/null; sleep 9
  s uiautomator dump /sdcard/u.xml >/dev/null 2>&1; X=$(s cat /sdcard/u.xml | tr '>' '\n' | grep -E 'content-desc="[^"]*(Hoy|Desde|Preventa|horarios)' | head -1 | grep -oE '\[[0-9]+,[0-9]+\]' | tr -d '[]' | tr ',\n' '  ')
  set -- $X; if [ $# = 4 ]; then s input tap $((($1+$3)/2)) $((($2+$4)/2)); sleep 5; cap 06d-cine; di "película de la cartelera: $(vivo) $(foco)"; s input keyevent 4; sleep 1; else di "cartelera: no la vi en pantalla ($X)"; fi
  abre $AV1; sleep 3; cap 07-cargando; sleep 14; di "AnimeAV1: $(pos) $(foco)"; s input tap $((AL/2)) $((AN/4)); sleep 1; cap 08-controles
  di "antes de apagar: $(pos)"; k KEYCODE_SLEEP; sleep 6; di "apagada: $(pos)"; k KEYCODE_WAKEUP 82; sleep 4; di "al volver: $(pos) $(foco) $(vivo)"; cap 09-al-volver
  k KEYCODE_MEDIA_PLAY; sleep 4; di "tras play: $(pos)"
  k KEYCODE_HOME; sleep 3; cap 10-flotante; di "ventana flotante: $(pos)"
  # saltar opening con los tiempos de AniSkip (Frieren 5: 2:33 a 4:03), volver, y siguiente con cuenta
  en(){ s am start -a android.intent.action.VIEW -d "$1" --el position_ms $2 -n $P/.PlayerActivity >/dev/null; }
  en $AV1 154500; sleep 11; cap 17-saltar-opening; di "en el opening: $(pos)"; s input tap $((AL-430)) $((AN-136)); sleep 2; cap 18-saltado; di "tras saltar (debe pasar de 243 s): $(pos)"
  en $AV1 1456000; sleep 9; cap 19-siguiente; di "cerca del final: $(pos)"
  # segundo sitio (qa/FuentePrueba): ver, siguiente, y que no se mezcle con el «psyren» de AnimeAV1
  tit(){ s dumpsys media_session | awk '/MochiPlayer com.mochi/{f=1} f&&/description=/{print; exit}' | sed 's/.*description=//'; }
  abre https://prueba.mochi.invalid/psyren/2; sleep 14; cap 15-otra-fuente; di "otra fuente: $(pos) $(tit)"; k KEYCODE_MEDIA_NEXT; sleep 10; di "otra fuente, siguiente: $(pos) $(tit)"
  s am force-stop $P; s am start -n $P/.PlayerActivity >/dev/null; sleep 9; cap 16-portada-dos-fuentes
  s am force-stop $P; s am start -n $P/.PlayerActivity >/dev/null; sleep 5
  abre https://animeav1.com/media/psyren/3; sleep 0.8; s input keyevent KEYCODE_HOME; sleep 12; di "INICIO mientras carga (no debe sonar): $(pos)"
  s am start -n $P/.PlayerActivity >/dev/null; sleep 4; di "al volver parte solo: $(pos)"
  # 5 → 6 → 5 conserva el minuto del 5
  abre $AV1; sleep 12; for i in 1 2 3 4 5 6; do s input keyevent KEYCODE_MEDIA_FAST_FORWARD; sleep 0.4; done; sleep 4; di "cap. 5 en: $(pos)"
  k KEYCODE_MEDIA_NEXT; sleep 9; di "siguiente (6): $(pos)"; k KEYCODE_MEDIA_PREVIOUS; sleep 9; di "de vuelta al 5: $(pos)"
  # internet cortado 40 s a mitad de capítulo: tiene que seguir en nuestro reproductor
  s svc wifi disable; s svc data disable; for i in 1 2 3 4 5 6 7 8; do s input keyevent KEYCODE_MEDIA_FAST_FORWARD; sleep 0.3; done; sleep 40; di "40 s sin red: $(pos) $(foco)"
  s svc wifi enable; s svc data enable; sleep 22; di "con red de nuevo: $(pos) $(foco)"
  s svc wifi disable; s svc data disable; sleep 3; abre https://animeav1.com/media/psyren/4; sleep 8; cap 12-sin-red; di "sin red: $(pos) $(foco)"
  s svc wifi enable; s svc data enable; sleep 9; s input tap $((AL/2)) $((AN/3)); for i in 1 2 3 4 5 6 7 8; do sleep 2.5; X=$(pos); case "$X" in *PLAYING*) break;; esac; done; di "reintentar con red: $X tras $i pasos de ~3 s"; cap 13-reintentado
  # mala red: 3 Mbps con demora, tres microcortes y un salto. Tiene que avanzar y seguir en nuestro reproductor
  s am force-stop $P; s am start -n $P/.PlayerActivity >/dev/null; sleep 4; adb emu network speed 3000:3000 >/dev/null; adb emu network delay 120:250 >/dev/null
  abre https://animeav1.com/media/sousou-no-frieren/9; sleep 20; di "mala red, a los 20 s: $(pos)"
  for c in 1 2 3; do s svc wifi disable; s svc data disable; sleep 4; s svc wifi enable; s svc data enable; sleep 26; di "mala red, corte $c: $(pos) $(foco)"; done
  for i in 1 2 3 4 5 6 7 8; do s input keyevent KEYCODE_MEDIA_FAST_FORWARD; sleep 0.3; done
  for i in 1 2 3 4 5 6 7 8 9 10; do sleep 4; case "$(pos)" in *PLAYING*) break;; esac; done; di "mala red, salto de 4 min: $(pos) tras $((i*4)) s"; sleep 30; di "mala red, 30 s después: $(pos) $(foco)"
  adb emu network speed full >/dev/null; adb emu network delay none >/dev/null
  # letra del sistema al 130 %: nada cortado ni encimado
  s am force-stop $P; s settings put system font_scale 1.3; s am start -n $P/.PlayerActivity >/dev/null; sleep 9; cap 20-letra-grande-inicio
  s input tap $((AN*38/100)) $((AL*925/1000)); sleep 2; s input text psyren; s input keyevent 66; sleep 9; cap 21-letra-grande-buscar; s input tap $((AN*20/100)) $((AL*32/100)); sleep 6; cap 22-letra-grande-ficha
  en $AV1 600000; sleep 10; s input tap $((AL/2)) $((AN/4)); sleep 1; cap 23-letra-grande-video; s settings put system font_scale 1.0
  # aviso de capítulo nuevo: se finge que lo último avisado de Psyren fue el 1 y se fuerza la revisión dos veces
  adb root >/dev/null 2>&1; sleep 3; adb wait-for-device; s am force-stop $P; s pm grant $P android.permission.POST_NOTIFICATIONS
  U=$(s stat -c %u /data/data/$P); N=$(curl -s https://animeav1.com/ | grep -oE 'slug:"[a-z0-9-]+",title:"[^"]*"\},number:[0-9]+' | head -1 | sed -E 's/slug:"([^"]+)".*/\1/')
  adb shell "mkdir -p /data/data/$P/shared_prefs; echo '<?xml version=\"1.0\" encoding=\"utf-8\" standalone=\"yes\" ?><map><string name=\"avisos\">{&quot;$N&quot;:{&quot;t&quot;:&quot;Prueba&quot;,&quot;n&quot;:0}}</string></map>' > /data/data/$P/shared_prefs/avisos.xml; chown $U:$U /data/data/$P/shared_prefs/avisos.xml; restorecon /data/data/$P/shared_prefs/avisos.xml"
  s am start -n $P/.PlayerActivity >/dev/null; sleep 6
  av(){ s dumpsys notification --noredact | grep -c "NotificationRecord.*pkg=$P"; }
  s cmd jobscheduler run -f $P 51 >/dev/null; sleep 9; di "aviso de $N: $(av) $(s dumpsys notification --noredact | grep -A40 "pkg=$P" | grep -m1 'android.text=')"
  s service call notification 1 >/dev/null 2>&1; s cmd jobscheduler run -f $P 51 >/dev/null; sleep 8; di "segunda revisión (no debe repetir): $(av)"; s cmd statusbar expand-notifications; sleep 2; cap 14-aviso; s cmd statusbar collapse
  s am start -n $P/.PlayerActivity >/dev/null; sleep 2; k KEYCODE_BACK; sleep 1; k KEYCODE_BACK; sleep 3; cap 11-portada-despues; di "después de salir: $(foco) $(vivo)"
else
  k 20 20 22 22; sleep 1; cap 02-filas; k 20 20; sleep 1; cap 03-mas-filas
  k 21 21 21 21 21; k 20; k 23; sleep 2; s input text boticaria; s input keyevent 66; sleep 10; cap 03b-buscar; k 23; sleep 6; cap 03c-ficha-anime; di "ficha de anime en la tele: $(vivo)"
  k 20; k 22; k 22; sleep 1; cap 03d-ficha-foco; k 4; sleep 1; k 4; sleep 1; k 4; sleep 2; di "tras la ficha: $(foco)"
  s am force-stop $P; s am start -n $P/.PlayerActivity >/dev/null; sleep 8
  k 21 21 21 21 21; sleep 1; cap 04-barra; k 20 20; sleep 2; cap 05-iptv
  abre $AV1; sleep 4; cap 06-cargando; sleep 14; cap 07-video; di "AnimeAV1 en la tele: $(foco)"
  k 19; sleep 1; cap 08-controles; k 22; k 23; sleep 1; cap 09-idioma; k 20; k 23; sleep 6; cap 10-otro-audio
  k 22 22; sleep 3; cap 11-adelantado
  abre https://prueba.mochi.invalid/psyren/2; sleep 14; cap 11b-nativo; k 19; sleep 1; cap 11c-controles; k 4; sleep 1; s input keyevent 19 22 22 22 22 23; sleep 1.5; cap 11d-mas; k 4; sleep 0.5; k 4; sleep 1; di "otra fuente en la tele: $(foco)"
  k 26; sleep 5; k 224; sleep 9; cap 12-tras-standby; di "tras standby: $(foco) $(vivo)"
  s svc wifi disable; s svc data disable; sleep 3; abre https://animeav1.com/media/psyren/4; sleep 9; cap 12b-sin-red; k 4; sleep 2; di "sin red, un Atrás: $(foco)"; s svc wifi enable; s svc data enable
  k 4; sleep 1; k 4; sleep 4; cap 13-atras; di "tras Atrás: $(foco) $(vivo)"
fi
s dumpsys meminfo $P | grep -E 'TOTAL PSS' | tee -a "$R"
s logcat -d -s MochiPlayer PuenteWeb ProveedorIA AndroidRuntime | tail -150 > "$OUT/$T-logcat.txt"
di "caídas: $(grep -c 'FATAL EXCEPTION' "$OUT/$T-logcat.txt")"
