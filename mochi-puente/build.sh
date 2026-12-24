#!/bin/sh
# Compila Mochi Puente (paquete com.mochi.puente) sin Gradle -> out/MochiPuente.apk
# Uso: SDK=<android-34.jar> BT=<carpeta build-tools 34> KS=<keystore mochi> KS_PASS=… KEY_ALIAS=… KEY_PASS=… sh build.sh
# Lo corre GitHub Actions (.github/workflows/mochi-puente.yml) con la llave «mochi» de los secretos.
set -e
cd "$(dirname "$0")"
: "${SDK:?falta SDK=ruta a android.jar}"; : "${BT:?falta BT=carpeta de build-tools}"; : "${KS:?falta KS=keystore}"
rm -rf out && mkdir -p out/gen out/classes out/flat out/pack
# 1.13: las pantallas usan Mochi Diseño (Diseno.java); ninguna inventa colores, tamaños ni ventanas del sistema
if grep -nE '0x[0-9A-Fa-f]{8}|AlertDialog|Color\.|Toast|setTextSize|(texto|titulo)\([^;]*, [0-9]+(\.[0-9]+)?f?,' src/com/mochi/puente/Principal.java; then echo "ERROR: fuera de Mochi Diseño"; exit 1; fi
# 1.13: versionCode = número de compilación (CODIGO), para que el actualizador sepa cuál es más nueva
"$BT/aapt2" compile --dir res -o out/flat/res.zip
"$BT/aapt2" link -o out/res.apk -I "$SDK" --manifest AndroidManifest.xml ${CODIGO:+--replace-version --version-code "$CODIGO"} -A assets --java out/gen out/flat/res.zip
# 1.7: NewPipe Extractor (módulo Parlante) en libs/jar (lo deja libs/traer-newpipe.sh)
LIBS=$(ls libs/jar/*.jar 2>/dev/null | tr '\n' ':')
[ -n "$LIBS" ] || { echo "ERROR: falta libs/jar (corre: sh libs/traer-newpipe.sh)"; exit 1; }
javac --release 17 -nowarn -encoding UTF-8 -Xlint:-options -cp "$SDK:$LIBS" -d out/classes $(find src out/gen -name '*.java')
[ -f out/classes/com/mochi/puente/Principal.class ] || { echo "ERROR de compilación"; exit 1; }
"$BT/d8" --release --min-api 31 --lib "$SDK" --output out/pack $(find out/classes -name '*.class') libs/jar/*.jar
cp out/res.apk out/u.apk
# todos los .dex (NewPipe + Rhino + Kotlin pasan de 64K métodos) y los recursos de las bibliotecas (p. ej. mensajes de Rhino)
python3 - <<'PY'
import zipfile, glob, os
z = zipfile.ZipFile('out/u.apk', 'a', zipfile.ZIP_DEFLATED)
for d in sorted(glob.glob('out/pack/*.dex')): z.write(d, os.path.basename(d))
vistos = set(z.namelist())
for j in sorted(glob.glob('libs/jar/*.jar')):
    with zipfile.ZipFile(j) as s:
        for n in s.namelist():
            if n.endswith('/') or n.endswith('.class') or n.upper().startswith('META-INF/') or n in vistos: continue
            if n.endswith(('.kotlin_module', '.kotlin_builtins', '.proto')): continue
            z.writestr(n, s.read(n)); vistos.add(n)
z.close()
PY
"$BT/zipalign" -f 4 out/u.apk out/a.apk
"$BT/apksigner" sign --ks "$KS" --ks-pass "pass:${KS_PASS:?falta KS_PASS}" --ks-key-alias "${KEY_ALIAS:?falta KEY_ALIAS}" --key-pass "pass:${KEY_PASS:?falta KEY_PASS}" --out out/MochiPuente.apk out/a.apk
echo "OK -> $(pwd)/out/MochiPuente.apk"
