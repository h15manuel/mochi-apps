#!/bin/sh
# Compila Mochi Player sin Gradle -> out/Player.apk
# Uso: SDK=<android.jar> BT=<carpeta build-tools> [KS=<keystore>] sh build.sh
# Variables opcionales: KS (obligatorio: keystore casita), KS_PASS, KEY_ALIAS, KEY_PASS
#   (por defecto: android / casita / android).
# Media3 1.11.1 y sus dependencias ya vienen en libs/ (bajadas con Maven desde deps/pom.xml).
set -e
cd "$(dirname "$0")"
: "${SDK:?falta SDK=ruta a android.jar}"; : "${BT:?falta BT=carpeta de build-tools}"
KS=${KS:?falta KS=ruta al keystore casita}
CP=$(ls libs/*.jar | tr '\n' ':')
mkdir -p build out
# 1) Librerías (Media3 y dependencias) a dex: solo cuando cambian
SUM=$(ls -l libs | md5sum | cut -c1-12)
if [ ! -f build/libdex/$SUM ]; then
  rm -rf build/libdex && mkdir -p build/libdex
  "$BT/d8" --release --min-api 23 --lib "$SDK" --output build/libdex libs/*.jar >build/libdex.log 2>&1 || { tail -20 build/libdex.log; exit 1; }
  touch build/libdex/$SUM
fi
# 2) Recursos y código propio
rm -rf build/classes build/dex build/gen && mkdir -p build/classes build/dex build/gen
"$BT/aapt" package -f -m -J build/gen -M AndroidManifest.xml -S res -A assets -I "$SDK" -F build/unsigned.apk
# Clave de TMDB incluida al compilar (del secreto de GitHub TMDB_API_KEY). Se genera en build/ (ignorado): nunca va al repo.
# La clave del aparato (Ajustes/ADB) siempre manda sobre esta. Vacía si no hay secreto: la app la pide como antes.
mkdir -p build/gen/com/mochi/player
TMDB_SAN=$(printf '%s' "${TMDB_API_KEY:-}" | tr -cd 'A-Za-z0-9._-')
printf 'package com.mochi.player;\nfinal class BuildKeys {\n    private BuildKeys() { }\n    static final String TMDB = "%s";\n    static final String FUENTE_QA = "%s";\n}\n' "$TMDB_SAN" "$([ "${QA:-}" = 1 ] && echo com.mochi.player.FuentePrueba)" > build/gen/com/mochi/player/BuildKeys.java
# QA=1: suma la fuente falsa de qa/ (nunca en lo que se publica)
[ "${QA:-}" != 1 ] || cp qa/FuentePrueba.java build/gen/com/mochi/player/
javac -nowarn --release 11 -cp "$SDK:$CP" -d build/classes $(find src build/gen -name '*.java') > build/javac.log 2>&1 || { cat build/javac.log; echo "Java no compiló: no se arma el APK"; exit 1; }
[ -f build/classes/com/mochi/player/PlayerActivity.class ] || { echo "ERROR de compilación"; exit 1; }
"$BT/d8" --release --min-api 23 --lib "$SDK" $(for j in libs/*.jar; do printf -- "--classpath %s " $j; done) --output build/dex $(find build/classes -name '*.class')
# 3) Empaquetar: classes.dex = app, classes2.. = librerías
rm -rf build/pack && mkdir build/pack && cp build/dex/classes.dex build/pack/
n=2; for d in $(ls build/libdex/*.dex | sort -V); do cp $d build/pack/classes$n.dex; n=$((n+1)); done
python3 -c "
import zipfile,os
z=zipfile.ZipFile('build/unsigned.apk','a',zipfile.ZIP_DEFLATED)
for f in sorted(os.listdir('build/pack')): z.write('build/pack/'+f,f)
z.close()"
"$BT/zipalign" -f 4 build/unsigned.apk build/aligned.apk
"$BT/apksigner" sign --ks "$KS" --ks-pass "pass:${KS_PASS:?falta KS_PASS}" --ks-key-alias "${KEY_ALIAS:?falta KEY_ALIAS}" --key-pass "pass:${KEY_PASS:?falta KEY_PASS}" --out out/Player.apk build/aligned.apk
echo "OK -> $(pwd)/out/Player.apk ($(du -h out/Player.apk | cut -f1))"
