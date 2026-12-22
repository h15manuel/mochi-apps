#!/bin/bash
# 5.6: videos de redes y enlaces directos, con enlaces reales. Uso: enlaces.sh <apk> <carpeta> <telefono|tele>
# De cada uno: dos capturas con el tiempo distinto, lo que dice la propia pantalla (VideoRed en el logcat) y si suena.
APK=$1; OUT=$2; T=$3; mkdir -p "$OUT"; R="$OUT/resultado.txt"; P=com.mochi.player
s(){ adb shell "$@" </dev/null | tr -d '\r'; }
cap(){ adb exec-out screencap -p > "$OUT/$T-$1.png"; }
di(){ echo "[$(date +%T)] $*" | tee -a "$R"; }
foco(){ s dumpsys window | grep -m1 mCurrentFocus | sed 's/.* //'; }
abre(){ s "am start -a android.intent.action.VIEW -d '$1' -n $P/.PlayerActivity" >/dev/null; }
suena(){ s dumpsys audio | grep -E "AudioPlaybackConfiguration.*state:started" | grep -oE 'type:[^ ]*|u/pid:[0-9/]+|state:[a-z]+' | tr '\n' ' '; }
ver(){   # nombre enlace [segundos para partir]
  s logcat -c; abre "$2"; sleep "${3:-16}"; s input keyevent 19; sleep 0.8; cap "$1-a"; di "$1 · pantalla: $(foco)"; di "$1 · suena: $(suena)"; sleep 6; s input keyevent 19; sleep 0.8; cap "$1-b"
  s logcat -d -s VideoRed MochiPlayer AndroidRuntime chromium > "$OUT/$T-$1-logcat.txt"; di "$1 · $(grep -oE 'partió .*|fallo .*|primera imagen.*' "$OUT/$T-$1-logcat.txt" | tr '\n' ' ')"
}
adb install -r "$APK" >/dev/null; s settings put global hide_error_dialogs 1; s settings put secure immersive_mode_confirmations confirmed
di "WebView: $(s dumpsys webviewupdate | grep -m1 'Current WebView')"
s am start -n $P/.PlayerActivity >/dev/null; sleep 12
S=https://www.facebook.com/share/v
ver fb1 $S/1EHo9MC5Fk/ 22; ver fb2 $S/1CeLBhASWk/
# control: pausa, sigue, adelantar, atrás
s input keyevent 23; sleep 1; cap fb2-pausa; di "en pausa, suena: $(suena)"; s input keyevent 23; sleep 2; s input keyevent 22; sleep 0.7; cap fb2-adelanta; s input keyevent 4; sleep 2; di "tras Atrás: $(foco)"; cap fb2-atras
ver fb3 $S/1Ebjo3c6n3/; ver fb4 $S/1AvrJxqDmj/
ver tiktok https://www.tiktok.com/@scout2015/video/6718335390845095173
ver instagram https://www.instagram.com/reel/DhOLwWypYaq/
ver m3u8 https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8 12; ver mp4 https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8https://www.facebook.com/ 9
ver x https://x.com/SpaceX/status/1732824684683784516; ver vimeo https://vimeo.com/76979871; ver dailymotion https://www.dailymotion.com/video/x8jnovx; ver streamable https://streamable.com/moo
ver no-existe https://www.facebook.com/reel/1000000000000001 14; s input keyevent 4; sleep 2; di "tras el aviso, Atrás: $(foco)"
ver pagina https://en.wikipedia.org/wiki/Big_Buck_Bunny 16
# compartir desde otra app (SEND), con texto alrededor y enlaces pegados
s logcat -c; s "am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT 'Mira esto: $S/1CeLBhASWk/$S/1Ebjo3c6n3/ jaja' -n $P/.PlayerActivity" >/dev/null; sleep 14; cap compartir; di "compartir: $(foco) $(s logcat -d -s VideoRed | grep -oE 'partió .*')"
s input keyevent 4; sleep 1; s am force-stop $P; s am start -n $P/.PlayerActivity >/dev/null; sleep 9; cap seguir-viendo
adb root >/dev/null 2>&1; sleep 3; adb wait-for-device; s "grep -oE 'name=.recents.>.*' /data/data/$P/shared_prefs/p.xml" | sed 's/&quot;/"/g' > "$OUT/$T-historial.txt"; di "historial: $(grep -oE '"t":"[^"]*"' "$OUT/$T-historial.txt" | tr '\n' ' ')"
di "caídas: $(cat "$OUT/$T"-*logcat.txt | grep -c 'FATAL EXCEPTION')"
