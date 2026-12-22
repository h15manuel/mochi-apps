#!/bin/sh
# Compila Mochi Hija sin Gradle (aapt2 + javac + R8 + apksigner).
# Uso: SDK=<android.jar> BT=<carpeta build-tools> KS=<keystore> sh build.sh
# Variables opcionales: KS_PASS, KEY_ALIAS, KEY_PASS (por defecto: android / casita / android)
#
# R8 solo junta las clases: el código queda intacto (sin ofuscar ni optimizar).
set -e
cd "$(dirname "$0")"
: "${SDK:?falta SDK=ruta a android.jar}"; : "${BT:?falta BT=carpeta de build-tools}"; : "${KS:?falta KS=keystore}"
LIBS="libs/api.jar libs/provider.jar libs/aidl.jar libs/shared.jar"
rm -rf out && mkdir -p out/gen out/classes out/flat out/dex out/assets
cp assets/* out/assets/ && cp NOVEDADES.md out/assets/novedades.md   # la app muestra qué trae la versión instalada
"$BT/aapt2" compile --dir res -o out/flat/res.zip
"$BT/aapt2" link -o out/res.apk -I "$SDK" --manifest AndroidManifest.xml -A out/assets --java out/gen out/flat/res.zip
javac --release 8 -nowarn -encoding UTF-8 -cp "$SDK:$(echo $LIBS | tr ' ' ':')" -d out/classes $(find src out/gen -name '*.java')
java -cp "$BT/lib/d8.jar" com.android.tools.r8.R8 --release --min-api 30 --lib "$SDK" --pg-conf proguard.pro \
  --output out/dex $(find out/classes -name '*.class') $LIBS
ls out/dex
cp out/res.apk out/u.apk
(cd out/dex && zip -q ../u.apk classes*.dex)
"$BT/zipalign" -f 4 out/u.apk out/a.apk
"$BT/apksigner" sign --ks "$KS" --ks-pass "pass:${KS_PASS:?falta KS_PASS}" --ks-key-alias "${KEY_ALIAS:?falta KEY_ALIAS}" --key-pass "pass:${KEY_PASS:?falta KEY_PASS}" --out out/Hija.apk out/a.apk
ls -la out/Hija.apk
