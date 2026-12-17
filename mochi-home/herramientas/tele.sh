#!/bin/bash
# Actualiza el recuadro de Claude Code en la TCL (Mochi Home 6.17+).
# Uso: tele.sh <porcentaje> "<texto>" [imagen]      ·  tele.sh ocultar
TV=${TV:?pon TV=<IP de la tele>:5555}
A="adb -s $TV"
if [ "$1" = ocultar ]; then $A shell am broadcast -a com.mochi.home.CLAUDE --ez ocultar true >/dev/null; exit; fi
F=$(ls -t /root/.claude/projects/-mnt-sdcard-Documents-Claude-Code/*.jsonl | head -1)
G=$(python3 - "$F" <<'P'
import json,sys,datetime
tot=0;out=0;seen=set();first=None;last=None
for l in open(sys.argv[1]):
    try: d=json.loads(l)
    except: continue
    ts=d.get('timestamp')
    if ts: first=first or ts; last=ts
    m=d.get('message')
    if not isinstance(m,dict): continue
    u=m.get('usage'); i=m.get('id')
    if u and i not in seen:
        seen.add(i); out+=u.get('output_tokens',0)
        tot+=sum(v for v in u.values() if isinstance(v,int))
def f(n): return f"{n/1e6:.1f} M".replace('.',',') if n>=1e6 else f"{n//1000} mil"
p=lambda s: datetime.datetime.fromisoformat(s.replace('Z','+00:00'))
mins=int((p(last)-p(first)).total_seconds()//60) if first else 0
print(f"Gasto: {f(tot)} tokens ({f(out)} escritos) · {mins} min")
P
)
q(){ printf "'%s'" "$(printf %s "$1" | sed "s/'/'\\\\''/g")"; }
IMG=()
if [ -n "$3" ] && [ -f "$3" ]; then
  ffmpeg -loglevel error -y -i "$3" -vf "scale='min(480,iw)':-2" -q:v 6 /tmp/tele.jpg && IMG=(--es img "$(base64 -w0 /tmp/tele.jpg)")
elif [ "$3" = sin ]; then IMG=(--es img "''")
fi
$A shell am broadcast -a com.mochi.home.CLAUDE --es gasto "$(q "$G")" --ei pct "$1" --es txt "$(q "$2")" "${IMG[@]}" | tail -1
