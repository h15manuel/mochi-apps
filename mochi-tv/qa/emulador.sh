#!/bin/bash
# Capturas de la hoja «Abrir en la tele» en un emulador, con teles de mentira. Uso: emulador.sh <apk> <carpeta>
APK=$1; OUT=$2; mkdir -p "$OUT"; R="$OUT/resultado.txt"; P=com.mochi.twitch; AQUI=$(dirname "$0")
K1=$(openssl rand -hex 32); K2=$(openssl rand -hex 32); K3=$(openssl rand -hex 32)
python3 "$AQUI/tele_falsa.py" 8767:$K1:21 8768:$K2:20 > "$OUT/teles.txt" 2>&1 & TF=$!
s(){ adb shell "$@" </dev/null | tr -d '\r'; }
di(){ echo "[$(date +%T)] $*" | tee -a "$R"; }
cap(){ adb exec-out screencap -p > "$OUT/$1.png"; }
FB=https://www.facebook.com/share/v/1CeLBhASWk/https://www.facebook.com/share/v/1Ebjo3c6n3/
YT='https://youtu.be/dQw4w9WgXcQ?si=abc'
# prefs <teles: 0|1|3> <look json>
prefs(){
  s am force-stop $P; local D=/data/data/$P/shared_prefs dev="" ks="" q='&quot;'
  t1="{${q}slot${q}:${q}1${q},${q}name${q}:${q}Pieza${q},${q}hid${q}:${q}a${q}}"; t2="{${q}slot${q}:${q}2${q},${q}name${q}:${q}TV-Box${q},${q}hid${q}:${q}b${q}}"; t3="{${q}slot${q}:${q}3${q},${q}name${q}:${q}Living${q},${q}hid${q}:${q}c${q}}"
  [ "$1" -ge 1 ] && dev="$t1" && ks="<string name=\"key\">$K1</string><string name=\"lan\">10.0.2.2:8767</string><int name=\"proto\" value=\"21\"/>"
  [ "$1" -ge 3 ] && dev="$t1,$t2,$t3" && ks="$ks<string name=\"key@2\">$K2</string><string name=\"lan@2\">10.0.2.2:8768</string><int name=\"proto@2\" value=\"20\"/><string name=\"key@3\">$K3</string><string name=\"lan@3\">10.0.2.2:8799</string>"
  echo "<?xml version=\"1.0\" encoding=\"utf-8\" standalone=\"yes\" ?><map>$ks<string name=\"devices\">[$dev]</string><string name=\"look\">$(echo "$2" | sed 's/"/\&quot;/g')</string><boolean name=\"asked_battery\" value=\"true\"/></map>" > /tmp/tele.xml
  adb push /tmp/tele.xml /data/local/tmp/tele.xml >/dev/null; U=$(s stat -c %u /data/data/$P)
  s "mkdir -p $D; cp /data/local/tmp/tele.xml $D/tele.xml; chown -R $U:$U $D; chmod 771 $D; chmod 660 $D/tele.xml; restorecon -R $D"
}
comparte(){ s am start -a android.settings.SETTINGS >/dev/null; sleep 1.5; quieto; s "am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT '$1' -n $P/.ShareActivity" >/dev/null; sleep "${2:-6}"; }
# toca <texto>: busca el texto (o descripción) en la pantalla y lo toca
toca(){ s uiautomator dump /sdcard/v.xml >/dev/null 2>&1; local b=$(s cat /sdcard/v.xml | tr '>' '\n' | grep -F "=\"$1" | tail -1 | grep -oE 'bounds="[^"]*"' | grep -oE '[0-9]+' | tr '\n' ' '); set -- $b "$1"; [ $# -ge 5 ] || { di "NO ENCONTRÉ «$1»"; return 1; }; s input tap $((($1+$3)/2)) $((($2+$4)/2)); }
pantalla(){ s dumpsys window | grep -m1 mCurrentFocus | sed 's/.* //'; }
chicos(){ s uiautomator dump /sdcard/v.xml >/dev/null 2>&1; s cat /sdcard/v.xml > "$OUT/$1.xml"; python3 - "$OUT/$1.xml" "$(s wm density | grep -oE '[0-9]+' | tail -1)" <<'PY' | tee -a "$R"
import re,sys
d=int(sys.argv[2])/160
for n in re.findall(r'<node [^>]*clickable="true"[^>]*>',open(sys.argv[1]).read()):
    a,b,c,e=map(int,re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n).groups())
    print(f"   toque {(c-a)/d:.0f}x{(e-b)/d:.0f} dp", "CHICO" if min(c-a,e-b)/d<47.5 else "", re.search(r'content-desc="([^"]*)"',n).group(1))
PY
}
adb root >/dev/null 2>&1; sleep 3; adb wait-for-device; adb install -r "$APK" >/dev/null; s pm grant $P android.permission.POST_NOTIFICATIONS
s settings put secure immersive_mode_confirmations confirmed; s settings put global hide_error_dialogs 1; s cmd uimode night yes; s logcat -c
# el inicio del emulador a veces se cuelga y su aviso tapa todo: fuera
s pm disable-user com.google.android.apps.nexuslauncher >/dev/null
quieto(){ for i in 1 2 3; do pantalla | grep -q "Not Responding\|nexuslauncher" || s dumpsys window | grep -q "Application Not Responding" || return; toca "Close app"; sleep 2; done; }
sleep 3; quieto
NEGRO='{"mode":"dark","color":2,"ui":90,"style":"mochy"}'; CLARO='{"mode":"light","color":2,"ui":90,"style":"cajita"}'; CAJITA='{"mode":"dark","color":2,"ui":90,"style":"cajita"}'
di "red: $(s dumpsys connectivity | grep -m1 'Active default network')"
prefs 1 "$NEGRO"; comparte "$FB"; cap 01-una-tele; di "abierta: $(pantalla)"; chicos 01
prefs 3 "$NEGRO"; comparte "$FB"; cap 02-varias-teles; chicos 02
toca "facebook.com"; sleep 1.5; cap 03-enlace-completo; toca "facebook.com"; sleep 1
toca "TV-Box"; sleep 1.5; cap 04-tele-sin-actualizar
s input keyevent 4; sleep 2; di "Atrás cierra: $(pantalla)"
comparte "$YT"; cap 05-youtube
toca "Ver en"; sleep 1.8; cap 06-enviando; sleep 3; cap 07-listo; sleep 4; di "listo se cierra sola: $(pantalla)"
comparte "https://www.tiktok.com/@scout2015/video/6718335390845095173"; cap 08-tiktok; s input tap 500 300; sleep 2; di "tocar afuera cierra: $(pantalla)"
comparte "https://www.instagram.com/reel/falla/"; toca "Ver en"; sleep 6.5; cap 09-error; chicos 09; toca "Elegir otra"; sleep 1.5; cap 10-otra-tele; toca "Living"; sleep 1; toca "Ver en"; sleep 9; cap 11-no-responde; s input keyevent 4; sleep 1
comparte "https://facebook.com.videos.evil.com/share/v/1"; cap 12-tramposo; s input keyevent 4; sleep 1
comparte "https://l.facebook.com/l.php?u=https%3A%2F%2Fevil.com"; cap 12b-salida; s input keyevent 4; sleep 1
comparte "Mira https://ejemplo.com/vivo/canal.m3u8?t=1 ahora"; cap 16-m3u8; s input keyevent 4; sleep 1
comparte "hola sin enlace"; cap 13-sin-enlace; s input keyevent 4; sleep 1
comparte "abcdefghij0123456789abcdefghij"; cap 14-sesion-twitch; toca "Usar en"; sleep 3; cap 15-sesion-lista; toca "Entendido"; sleep 2; di "sesión cierra: $(pantalla)"
prefs 3 "$CLARO"; s cmd uimode night no; comparte "$FB"; cap 20-claro-varias; toca "TV-Box"; sleep 1.5; cap 21-claro-sin-actualizar; s input keyevent 4; sleep 1
comparte "$YT"; cap 22-claro-youtube; toca "Ver en"; sleep 1.8; cap 23-claro-enviando; sleep 3; cap 24-claro-listo; sleep 3
comparte "https://www.instagram.com/reel/falla/"; toca "Ver en"; sleep 6.5; cap 25-claro-error; s input keyevent 4; sleep 1
prefs 1 "$CLARO"; comparte "$FB"; cap 26-claro-una-tele; s input keyevent 4
prefs 3 "$CAJITA"; s cmd uimode night yes; comparte "$YT"; cap 27-cajita-oscuro; s input keyevent 4
prefs 0 "$NEGRO"; comparte "$FB"; cap 28-sin-teles; s input keyevent 4
# dentro de la app: atajo «Enlace» y pegar
prefs 3 "$NEGRO"; s am start -n $P/.MainActivity >/dev/null; sleep 10; s input swipe 500 1700 500 900 300; sleep 2; cap 30-inicio; toca "Enlace"; sleep 2; cap 31-pegar; chicos 31
toca "Pegar lo que"; sleep 1.5; cap 32-portapapeles-vacio; toca android.widget.EditText; sleep 2.5; s input text "https://vimeo.com/76979871"; sleep 1.5; cap 33-escrito; toca "Seguir"; sleep 6; cap 34-desde-la-app; s input keyevent 4; sleep 1.5; di "Atrás en la app: $(pantalla)"
# otras hojas de siempre (se movió su marco): que sigan igual
s input swipe 500 700 500 1900 200; sleep 1.5; toca "Pieza"; sleep 2; cap 35-hoja-teles; s input keyevent 4; sleep 1
# acostado, letra grande, interfaz al 70 %, pantalla chica
prefs 3 "$NEGRO"; s settings put system accelerometer_rotation 0; s settings put system user_rotation 1; sleep 2; comparte "$YT"; cap 40-acostado; chicos 40; s settings put system user_rotation 0; sleep 3; cap 41-vuelta-a-parado; s input keyevent 4
s settings put system font_scale 1.8; comparte "$YT"; cap 42-letra-grande; toca "Ver en"; sleep 4; cap 43-letra-grande-listo; sleep 4; s settings put system font_scale 1.0
prefs 3 '{"mode":"dark","color":2,"ui":70,"style":"mochy"}'; comparte "$FB"; cap 44-interfaz-70; chicos 44; s input keyevent 4
prefs 3 "$NEGRO"; s wm size 720x1280; s wm density 320; sleep 3; comparte "$YT"; cap 45-pantalla-chica; s input keyevent 4; s wm size reset; s wm density reset
s logcat -d -s AndroidRuntime tele ORDEN | tail -120 > "$OUT/logcat.txt"; di "caídas: $(grep -c 'FATAL EXCEPTION' "$OUT/logcat.txt")"; kill $TF
